package techbuild

import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import java.time.Instant

fun loadProducts(ids:List<Long>):List<Product> {
    need(ids.size<=50 && ids.distinct().size==ids.size,message="Не более 50 разных товаров")
    if(ids.isEmpty()) return emptyList()
    val products=Products.selectAll().where { Products.id inList ids }.map { it.product() }
    need(products.size==ids.size,404,"Один из товаров не найден")
    return products
}
fun rules()=Rules.selectAll().map { it.rule() }
fun getBuild(id:Long,user:Long):Build {
    val row=Builds.selectAll().where { (Builds.id eq id) and (Builds.userId eq user) }.singleOrNull()?:throw ApiFailure(404,"Сборка не найдена")
    val items=loadProducts(BuildItems.selectAll().where { BuildItems.buildId eq id }.map { it[BuildItems.productId] })
    return Build(id,row[Builds.name],items,validateBuild(items,rules()))
}
fun saveBuild(user:Long,input:BuildInput,id:Long?=null):Build {
    need(input.name.isNotBlank() && input.name.length<=160 && input.productIds.isNotEmpty(),message="Укажите название и компоненты сборки")
    val items=loadProducts(input.productIds); val check=validateBuild(items,rules())
    need(items.map { it.category }.distinct().size==items.size,message="В одном слоте может быть только один товар")
    val result=if(id==null) Builds.insert { it[userId]=user; it[name]=input.name }[Builds.id] else { getBuild(id,user); Builds.update({Builds.id eq id}) { it[name]=input.name }; BuildItems.deleteWhere { buildId eq id }; id }
    items.forEach { p -> BuildItems.insert { it[buildId]=result; it[productId]=p.id } }
    return Build(result,input.name,items,check)
}
fun cart(user:Long):List<CartItem> = Cart.join(Products,JoinType.INNER,Cart.productId,Products.id).selectAll().where { Cart.userId eq user }.map { CartItem(it.product(),it[Cart.quantity]) }
fun lockUser(user:Long) { Users.selectAll().where { Users.id eq user }.forUpdate().single() }
fun changeCart(user:Long,input:CartChange) {
    need(input.quantity in 0..99,message="Количество от 0 до 99")
    lockUser(user)
    Cart.deleteWhere { (userId eq user) and (productId eq input.productId) }
    if(input.quantity==0) return
    val p=loadProducts(listOf(input.productId)).single()
    need(p.active && p.price>0 && p.stock>=input.quantity,409,"Товара нет в нужном количестве")
    Cart.insert { it[userId]=user; it[productId]=p.id; it[quantity]=input.quantity }
}
fun order(row:ResultRow):Order {
    val id=row[Orders.id]
    return Order(id,row[Orders.userId]?:0L,row[Orders.status],row[Orders.total],row[Orders.recipient],row[Orders.phone],row[Orders.address],row[Orders.note],row[Orders.createdAt],OrderItems.selectAll().where { OrderItems.orderId eq id }.map { OrderItem(it[OrderItems.productId],it[OrderItems.name],it[OrderItems.price],it[OrderItems.quantity]) })
}
fun checkout(user:Long,input:Checkout):Order {
    need(input.recipient.isNotBlank() && input.recipient.length<=120 && input.address.trim().length in 5..500 && input.note.length<=1000 && input.phone.matches(Regex("[+0-9() \\-]{7,30}")) && input.requestId.matches(Regex("[A-Za-z0-9-]{8,80}")),message="Проверьте получателя, телефон и адрес")
    lockUser(user)
    Orders.selectAll().where { (Orders.userId eq user) and (Orders.requestId eq input.requestId) }.singleOrNull()?.let { return order(it) }
    val entries=Cart.selectAll().where { Cart.userId eq user }.toList()
    need(entries.isNotEmpty(),message="Корзина пуста")
    val ids=entries.map { it[Cart.productId] }.sorted()
    val locked=Products.selectAll().where { Products.id inList ids }.orderBy(Products.id).forUpdate().map { it.product() }.associateBy { it.id }
    val items=entries.map { e -> val p=locked[e[Cart.productId]]?:throw ApiFailure(409,"Товар удалён"); val qty=e[Cart.quantity]; need(p.active && p.stock>=qty && p.price>0,409,"Недостаточный остаток или цена не назначена: ${p.name}"); OrderItem(p.id,p.name,p.price,qty) }
    val total=items.sumOf { Math.multiplyExact(it.price,it.quantity.toLong()) }
    val id=Orders.insert { it[userId]=user; it[status]="new"; it[Orders.total]=total; it[recipient]=input.recipient; it[phone]=input.phone; it[address]=input.address; it[note]=input.note; it[createdAt]=Instant.now().toString(); it[requestId]=input.requestId }[Orders.id]
    items.forEach { p -> OrderItems.insert { it[orderId]=id; it[productId]=p.productId; it[name]=p.name; it[price]=p.price; it[quantity]=p.quantity }; Products.update({Products.id eq p.productId}) { it[stock]=locked.getValue(p.productId).stock-p.quantity } }
    Cart.deleteWhere { userId eq user }
    return order(Orders.selectAll().where { Orders.id eq id }.single())
}
fun changeOrder(id:Long,status:String,user:Long?=null):Order {
    val row=Orders.selectAll().where { Orders.id eq id }.forUpdate().singleOrNull()?:throw ApiFailure(404,"Заказ не найден")
    if(user!=null) need(row[Orders.userId]==user,404,"Заказ не найден")
    val before=row[Orders.status]
    val allowed=mapOf("new" to setOf("processing","cancelled"),"processing" to setOf("shipped","cancelled"),"shipped" to setOf("completed"))
    need(status==before || status in (allowed[before]?:emptySet()),409,"Недопустимый переход статуса")
    if(user!=null) need(status=="cancelled",403,"Можно только отменить заказ")
    if(before!=status && status=="cancelled") {
        val items=OrderItems.selectAll().where { OrderItems.orderId eq id }.toList().sortedBy { it[OrderItems.productId] }
        items.forEach { i -> val p=Products.selectAll().where { Products.id eq i[OrderItems.productId] }.forUpdate().single(); Products.update({Products.id eq p[Products.id]}) { it[stock]=p[Products.stock]+i[OrderItems.quantity] } }
    }
    Orders.update({Orders.id eq id}) { it[Orders.status]=status }
    return order(Orders.selectAll().where { Orders.id eq id }.single())
}
fun template(row:ResultRow):Template {
    val id=row[Templates.id]; val ps=loadProducts(TemplateItems.selectAll().where { TemplateItems.templateId eq id }.map { it[TemplateItems.productId] })
    return Template(id,row[Templates.name],row[Templates.purpose],row[Templates.description],row[Templates.published],ps,validateBuild(ps,rules()))
}
fun saveTemplate(input:TemplateInput,id:Long?=null):Template {
    need(input.name.isNotBlank() && input.name.length<=160 && input.purpose in listOf("gaming","work","editing","server") && input.description.length<=2000,message="Проверьте название, назначение и описание")
    val ps=loadProducts(input.productIds); val check=validateBuild(ps,rules())
    need(ps.map { it.category }.distinct().size==ps.size,message="Несколько компонентов в одном слоте")
    if(input.published) need(check.compatible,message="Для публикации нужна полная совместимая сборка без непроверенных параметров: ${(check.errors+check.warnings).joinToString()}")
    val result=if(id==null) Templates.insert { it[name]=input.name; it[purpose]=input.purpose; it[description]=input.description; it[published]=input.published }[Templates.id] else { need(Templates.update({Templates.id eq id}) { it[name]=input.name; it[purpose]=input.purpose; it[description]=input.description; it[published]=input.published }>0,404,"Шаблон не найден"); TemplateItems.deleteWhere { templateId eq id }; id }
    ps.forEach { p -> TemplateItems.insert { it[templateId]=result; it[productId]=p.id } }
    return template(Templates.selectAll().where { Templates.id eq result }.single())
}
fun audit(actor:Long,action:String,target:Any) { Audit.insert { it[actorId]=actor; it[Audit.action]=action; it[Audit.target]=target.toString(); it[createdAt]=Instant.now().toString() } }
