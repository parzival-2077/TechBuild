package techbuild

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.mindrot.jbcrypt.BCrypt
import java.time.Instant
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

suspend fun <T> Store.io(block:Transaction.()->T):T = withContext(Dispatchers.IO) { tx(block) }
fun ApplicationCall.entityId():Long = parameters["id"]?.toLongOrNull()?.takeIf { it>0 }?:throw ApiFailure(400,"Некорректный идентификатор")
fun ApplicationCall.uid()=principal<JWTPrincipal>()!!.payload.subject.toLong()
fun canonicalEmail(value:String):String { val email=value.trim().lowercase(); need(email.length<=254 && email.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")),message="Некорректный email"); return email }
fun validPassword(s:String) { need(s.length>=10 && s.toByteArray().size<=72,message="Пароль: от 10 символов до 72 байт") }
class LoginLimiter(private val maxAttempts:Int=12) {
    private val windows=ConcurrentHashMap<String,Pair<Long,Int>>()
    @Synchronized fun check(key:String) {
        val now=System.currentTimeMillis(); if(windows.size>10000) windows.entries.removeIf { now-it.value.first>60000 }
        need(windows.size<12000 || windows.containsKey(key),429,"Слишком много запросов, повторите позже")
        val old=windows[key]; val next=if(old==null || now-old.first>60000) now to 1 else old.first to old.second+1
        windows[key]=next; need(next.second<=maxAttempts,429,"Слишком много попыток. Повторите через минуту")
    }
}
fun main() {
    fun env(k:String)=System.getenv(k)?.takeIf { it.isNotBlank() }?:error("Задайте переменную $k")
    val store=Store(env("DB_URL"),env("DB_USER"),env("DB_PASSWORD"))
    val secret=env("JWT_SECRET"); require(secret.length>=32) { "JWT_SECRET должен содержать не менее 32 символов" }
    val adminEmail=System.getenv("ADMIN_EMAIL"); val adminPassword=System.getenv("ADMIN_PASSWORD")
    if(!adminEmail.isNullOrBlank() && !adminPassword.isNullOrBlank()) store.tx {
        val email=canonicalEmail(adminEmail); validPassword(adminPassword)
        val exists=Users.selectAll().where { Users.email eq email }.singleOrNull()
        if(exists==null) Users.insert { it[Users.email]=email; it[name]="Администратор"; it[password]=BCrypt.hashpw(adminPassword,BCrypt.gensalt(12)); it[role]="admin"; it[active]=true; it[version]=0 }
        else require(exists[Users.role]=="admin") { "ADMIN_EMAIL уже занят покупателем; автоматическое повышение прав запрещено" }
    }
    System.getenv("CATALOG_FILE")?.takeIf { it.isNotBlank() }?.let { path ->
        store.tx { if(Products.selectAll().count()==0L) {
            val (products,_) = importedProducts(wire.parseToJsonElement(java.io.File(path).readText()).jsonArray)
            products.forEach { writeProduct(it) }
        } }
    }
    store.applyCourseworkCatalog()
    Runtime.getRuntime().addShutdownHook(Thread { store.close() })
    embeddedServer(Netty,port=System.getenv("PORT")?.toIntOrNull()?:8080,host="0.0.0.0") { module(store,secret) }.start(wait=true)
}
fun Application.module(store:Store,secret:String,keys:TokenKeys=TokenKeys.environment(secret),publicOrigin:String=System.getenv("PUBLIC_ORIGIN")?.takeIf { it.isNotBlank() }?:"https://localhost:8443") {
    val sessions=Sessions(keys);val limiter=LoginLimiter();val refreshLimiter=LoginLimiter(120)
    require(java.net.URI(publicOrigin).let { it.scheme=="https" && !it.host.isNullOrBlank() && it.userInfo==null && it.rawQuery==null && it.rawFragment==null && it.path.isNullOrEmpty() }) { "PUBLIC_ORIGIN must be an HTTPS origin without a trailing slash" }
    suspend fun ApplicationCall.respondSession(issued:IssuedSession,status:HttpStatusCode=HttpStatusCode.OK) {
        refreshCookie(issued.refresh,issued.remaining);response.header(HttpHeaders.CacheControl,"no-store");respond(status,issued.session)
    }
    install(ContentNegotiation) { json(wire) }
    install(CallLogging)
    install(StatusPages) {
        exception<ApiFailure> { call,c -> call.respond(HttpStatusCode.fromValue(c.code),ErrorMessage(c.message)) }
        exception<BadRequestException> { call,_ -> call.respond(HttpStatusCode.BadRequest,ErrorMessage("Проверьте формат запроса")) }
        exception<IllegalArgumentException> { call,c -> call.respond(HttpStatusCode.BadRequest,ErrorMessage(c.message?:"Проверьте данные")) }
        exception<kotlinx.serialization.SerializationException> { call,_ -> call.respond(HttpStatusCode.BadRequest,ErrorMessage("Некорректный JSON")) }
        exception<Throwable> { call,c ->
            val duplicate=generateSequence(c as Throwable?) { it.cause }.filterIsInstance<java.sql.SQLException>().any { it.sqlState=="23505" }
            if(duplicate) call.respond(HttpStatusCode.Conflict,ErrorMessage("Запись с такими уникальными данными уже существует"))
            else { this@module.log.error("Ошибка запроса",c); call.respond(HttpStatusCode.InternalServerError,ErrorMessage("Сервис временно недоступен. Повторите запрос")) }
        }
    }
    install(Authentication) { jwt("jwt") {
        realm="TechBuild"
        verifier(keys.verifier)
        validate { credential ->
            val id=credential.payload.subject?.toLongOrNull()
            val version=credential.payload.getClaim("v").asInt()
            if(id==null) null else store.io { Users.selectAll().where { (Users.id eq id) and (Users.active eq true) }.singleOrNull()?.takeIf { it[Users.version]==version }?.let { JWTPrincipal(credential.payload) } }
        }
        challenge { _,_ -> call.respond(HttpStatusCode.Unauthorized,ErrorMessage("Войдите в аккаунт")) }
    } }
    suspend fun ApplicationCall.admin():Long { val id=uid(); need(store.io { Users.selectAll().where { Users.id eq id }.single()[Users.role]=="admin" },403,"Требуются права администратора"); return id }
    routing {
        install(createRouteScopedPlugin("RequestProtection") {
            onCall { call ->
                if(call.request.httpMethod in listOf(HttpMethod.Post,HttpMethod.Put,HttpMethod.Delete,HttpMethod.Patch)) call.checkCsrf(publicOrigin)
                if(call.request.path().startsWith("/api/")) call.response.header(HttpHeaders.CacheControl,"no-store")
            }
        })
        get("/api/health") { store.io { exec("SELECT 1") {} }; call.respond(Health("ok")) }
        post("/api/auth/register") {
            limiter.check(call.request.headers["X-Real-IP"]?:call.request.local.remoteHost)
            val input=call.receive<Credentials>(); val email=canonicalEmail(input.email); validPassword(input.password)
            requireRegistrationConsent(input)
            need(input.name.trim().length in 1..120,message="Укажите имя до 120 символов")
            val hash=withContext(Dispatchers.Default) { BCrypt.hashpw(input.password,BCrypt.gensalt(12)) }
            val session=store.io { val id=Users.insert { it[Users.email]=email; it[name]=input.name.trim(); it[password]=hash; it[role]="customer"; it[active]=true; it[version]=0 }[Users.id]
                PersonalDataConsents.insert {
                    it[userId]=id;it[acceptedAt]=Instant.now().toString();it[consentVersion]=CONSENT_VERSION;it[privacyVersion]=PRIVACY_VERSION
                    it[consentText]=personalDataConsentText;it[privacyText]=privacyPolicyText
                }
                securityAudit(id,"auth.register.success");sessions.issue(Users.selectAll().where { Users.id eq id }.single()) }
            call.respondSession(session,HttpStatusCode.Created)
        }
        post("/api/auth/login") {
            try {
                limiter.check(call.request.headers["X-Real-IP"]?:call.request.local.remoteHost)
                val input=call.receive<Credentials>();val email=canonicalEmail(input.email)
                val row=store.io { Users.selectAll().where { Users.email eq email }.singleOrNull() }
                val dummy="\$2a\$12\$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW"
                val valid=withContext(Dispatchers.Default) { input.password.toByteArray().size<=72 && BCrypt.checkpw(input.password,row?.get(Users.password)?:dummy) }
                need(valid && row!=null && row[Users.active],401,"Неверный email или пароль")
                val issued=store.io {
                    val current=Users.selectAll().where { Users.id eq row!![Users.id] }.forUpdate().singleOrNull()
                    need(current!=null && current[Users.active] && current[Users.password]==row!![Users.password],401,"Неверный email или пароль")
                    securityAudit(current!![Users.id],"auth.login.success");sessions.issue(current)
                }
                call.respondSession(issued)
            } catch(e:ApiFailure) {
                store.io { securityAudit(null,if(e.code==429)"auth.login.limited" else "auth.login.failed") };throw e
            } catch(e:BadRequestException) {
                store.io { securityAudit(null,"auth.login.malformed") };throw e
            } catch(e:kotlinx.serialization.SerializationException) {
                store.io { securityAudit(null,"auth.login.malformed") };throw e
            }
        }
        post("/api/auth/refresh") {
            val raw=call.request.cookies[REFRESH_COOKIE]?:""
            if(raw.isNotBlank()) refreshLimiter.check(call.request.headers["X-Real-IP"]?:call.request.local.remoteHost)
            val issued=store.io { sessions.rotate(raw)?.also { securityAudit(it.session.user.id,"auth.refresh.success") } }
            if(issued==null) {
                call.refreshCookie("",0);if(raw.isNotBlank())store.io { securityAudit(null,"auth.refresh.failed") }
                throw ApiFailure(401,"Сессия завершилась. Войдите снова")
            }
            call.respondSession(issued)
        }
        get("/api/categories") { call.respond(store.io { Categories.selectAll().map { Category(it[Categories.id],it[Categories.name]) } }) }
        get("/api/products") {
            val q=call.request.queryParameters
            val page=(q["page"]?.toIntOrNull()?:1).coerceIn(1,100000); val size=(q["size"]?.toIntOrNull()?:24).coerceIn(1,100)
            val adminView=q["admin"]=="true"
            if(adminView) { // Public routes do not trust a role flag; independently verify the JWT and current account.
                val token=call.request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?:throw ApiFailure(401,"Войдите")
                val jwt=try { keys.verify(token) } catch(_:Exception) { throw ApiFailure(401,"Войдите") }
                need(store.io { Users.selectAll().where { Users.id eq (jwt.subject.toLongOrNull()?:0) }.singleOrNull()?.let { it[Users.active] && it[Users.role]=="admin" && it[Users.version]==jwt.getClaim("v").asInt() } == true },403,"Требуются права администратора")
            }
            val result=store.io {
                val condition=Op.build {
                    var filter:Op<Boolean> = if(adminView) Op.TRUE else Products.active eq true
                    q["search"]?.takeIf { it.isNotBlank() }?.take(200)?.let { val text="%${it.lowercase().replace("%","\\%").replace("_","\\_")}%"; filter=filter and ((Products.name.lowerCase() like text) or (Products.brand.lowerCase() like text)) }
                    q["category"]?.takeIf { it.isNotBlank() }?.let { filter=filter and (Products.category eq it) }
                    q["brand"]?.takeIf { it.isNotBlank() }?.let { filter=filter and (Products.brand eq it) }
                    q["min"]?.toLongOrNull()?.let { filter=filter and (Products.price greaterEq it) }
                    q["max"]?.toLongOrNull()?.let { filter=filter and (Products.price lessEq it) }
                    if(adminView && q["missingPrice"]=="true") filter=filter and (Products.price eq 0)
                    if(q["stock"]=="true") filter=filter and (Products.stock greater 0)
                    q["spec"]?.takeIf { it.isNotBlank() }?.take(200)?.let { filter=filter and (Products.specs.castTo<String>(TextColumnType()).lowerCase() like "%${it.lowercase().replace("%","\\%").replace("_","\\_")}%") }
                    filter
                }
                val count=Products.selectAll().where { condition }.count()
                val sorted=Products.selectAll().where { condition }.let { query -> when(q["sort"]) { "price_asc"->query.orderBy(Products.price to SortOrder.ASC,Products.id to SortOrder.ASC); "price_desc"->query.orderBy(Products.price to SortOrder.DESC,Products.id to SortOrder.ASC); else->query.orderBy(Products.name to SortOrder.ASC,Products.id to SortOrder.ASC) } }
                ProductPage(sorted.limit(size).offset((page-1L)*size).map { it.product() },count,page,((count+size-1)/size).toInt())
            }; call.respond(result)
        }
        get("/api/products/{id}") { val id=call.entityId(); call.respond(store.io { Products.selectAll().where { (Products.id eq id) and (Products.active eq true) }.singleOrNull()?.product()?:throw ApiFailure(404,"Товар не найден") }) }
        post("/api/configurator/options") {
            val input=call.receive<ComponentQuery>()
            call.respond(store.io {
                val selected=loadProducts(input.selectedIds)
                val candidates=Products.selectAll().where { (Products.category eq input.category) and (Products.active eq true) }.map { it.product() }
                componentPage(candidates,selected,rules(),input)
            })
        }
        post("/api/configurator/check") { val ids=call.receive<CheckInput>(); call.respond(store.io { validateBuild(loadProducts(ids.productIds),rules()) }) }
        post("/api/recommendations") { val input=call.receive<RecommendationInput>(); call.respond(store.io { recommend(Products.selectAll().where { (Products.active eq true) and (Products.stock greater 0) }.map { it.product() },input,rules()) }) }
        get("/api/templates") { call.respond(store.io { Templates.selectAll().where { Templates.published eq true }.map { template(it) }.filter { it.validation.compatible } }) }
        authenticate("jwt") {
            get("/api/me") { call.respond(store.io { Users.selectAll().where { Users.id eq call.uid() }.single().user() }) }
            put("/api/me") {
                val input=call.receive<UserEdit>(); val email=canonicalEmail(input.email); need(input.name.trim().length in 1..120,message="Укажите имя")
                if(input.password.isNotBlank()) validPassword(input.password)
                val hash=if(input.password.isNotBlank()) withContext(Dispatchers.Default) { BCrypt.hashpw(input.password,BCrypt.gensalt(12)) } else null
                val issued=store.io {
                    val id=call.uid();val previous=Users.selectAll().where { Users.id eq id }.forUpdate().single()
                    if(hash!=null || email!=previous[Users.email]) {
                        need(input.currentPassword.toByteArray().size<=72 && BCrypt.checkpw(input.currentPassword,previous[Users.password]),403,"Для смены email или пароля укажите текущий пароль")
                        sessions.revoke(id)
                    }
                    Users.update({Users.id eq id}) { it[Users.email]=email;it[name]=input.name.trim();if(hash!=null)it[password]=hash }
                    securityAudit(id,"account.updated")
                    sessions.issue(Users.selectAll().where { Users.id eq id }.single())
                };call.respondSession(issued)
            }
            delete("/api/me") {
                limiter.check("delete:"+call.uid())
                val input=call.receive<DeleteAccount>();store.io { eraseAccount(call.uid(),input) }
                call.refreshCookie("",0);call.respond(Health("ok"))
            }
            post("/api/auth/logout") {
                store.io { lockUser(call.uid());sessions.revoke(call.uid());securityAudit(call.uid(),"auth.logout") }
                call.refreshCookie("",0);call.respond(Health("ok"))
            }
            get("/api/builds") { call.respond(store.io { Builds.selectAll().where { Builds.userId eq call.uid() }.orderBy(Builds.id,SortOrder.DESC).map { getBuild(it[Builds.id],call.uid()) } }) }
            post("/api/builds") { val input=call.receive<BuildInput>(); call.respond(HttpStatusCode.Created,store.io { saveBuild(call.uid(),input) }) }
            put("/api/builds/{id}") { val input=call.receive<BuildInput>(); val id=call.entityId(); call.respond(store.io { saveBuild(call.uid(),input,id) }) }
            delete("/api/builds/{id}") { val id=call.entityId(); store.io { getBuild(id,call.uid()); Builds.deleteWhere { Builds.id eq id } }; call.respond(Health("ok")) }
            get("/api/builds/{id}/pdf") { val id=call.entityId(); val build=store.io { getBuild(id,call.uid()) }; call.response.header(HttpHeaders.ContentDisposition,"attachment; filename=TechBuild-$id.pdf"); call.respondBytes(withContext(Dispatchers.IO) { buildPdf(build) },ContentType.Application.Pdf) }
            get("/api/cart") { call.respond(store.io { cart(call.uid()) }) }
            put("/api/cart") { val input=call.receive<CartChange>(); store.io { changeCart(call.uid(),input) }; call.respond(store.io { cart(call.uid()) }) }
            post("/api/cart/build") { val input=call.receive<CheckInput>(); store.io { lockUser(call.uid()); val ps=loadProducts(input.productIds); need(ps.isNotEmpty(),message="Сборка пуста"); ps.forEach { p -> val old=Cart.selectAll().where { (Cart.userId eq call.uid()) and (Cart.productId eq p.id) }.singleOrNull()?.get(Cart.quantity)?:0; changeCart(call.uid(),CartChange(p.id,old+1)) } }; call.respond(store.io { cart(call.uid()) }) }
            post("/api/orders") { val input=call.receive<Checkout>(); call.respond(HttpStatusCode.Created,store.io { checkout(call.uid(),input) }) }
            get("/api/orders") { val page=(call.request.queryParameters["page"]?.toIntOrNull()?:1).coerceIn(1,100000); call.respond(store.io { Orders.selectAll().where { Orders.userId eq call.uid() }.orderBy(Orders.id,SortOrder.DESC).limit(50).offset((page-1L)*50).map { order(it) } }) }
            post("/api/orders/{id}/cancel") { val id=call.entityId(); call.respond(store.io { changeOrder(id,"cancelled",call.uid()) }) }
            route("/api/admin") {
                post("/products") { val actor=call.admin(); val p=call.receive<Product>(); call.respond(HttpStatusCode.Created,store.io { val id=writeProduct(p); audit(actor,"product.create",id); loadProducts(listOf(id)).single() }) }
                put("/products/{id}") { val actor=call.admin(); val id=call.entityId(); val p=call.receive<Product>(); call.respond(store.io { writeProduct(p,id); audit(actor,"product.update",id); loadProducts(listOf(id)).single() }) }
                delete("/products/{id}") { val actor=call.admin(); val id=call.entityId(); store.io { need(Products.update({Products.id eq id}) { it[active]=false }>0,404,"Товар не найден"); audit(actor,"product.archive",id) }; call.respond(Health("ok")) }
                post("/import") {
                    val actor=call.admin(); val raw=call.receiveText(); need(raw.length<=8_000_000,message="Максимальный размер JSON — 8 МБ")
                    val (items,warnings)=importedProducts(wire.parseToJsonElement(raw).jsonArray)
                    call.respond(store.io { var inserted=0; var updated=0
                        items.forEach { p -> val old=Products.selectAll().where { Products.sourceId eq p.sourceId }.singleOrNull(); if(old==null) { writeProduct(p); inserted++ } else { val previous=old.product(); writeProduct(p.copy(stock=previous.stock,active=previous.active),previous.id); updated++ } }
                        audit(actor,"catalog.import","$inserted/$updated"); ImportResult(inserted,updated,warnings+"В файле нет остатков: новые товары импортированы с остатком 0")
                    })
                }
                get("/users") { call.admin(); val page=(call.request.queryParameters["page"]?.toIntOrNull()?:1).coerceAtLeast(1); call.respond(store.io { Users.selectAll().orderBy(Users.id).limit(50).offset((page-1L)*50).map { it.user() } }) }
                put("/users/{id}") { val actor=call.admin(); val id=call.entityId(); val input=call.receive<UserEdit>(); val email=canonicalEmail(input.email); need(input.name.length in 1..120 && input.role in listOf("admin","customer"),message="Проверьте пользователя"); need(id!=actor,409,"Свой аккаунт редактируйте в профиле"); call.respond(store.io { need(Users.update({Users.id eq id}) { it[Users.email]=email; it[name]=input.name; it[role]=input.role; it[active]=input.active; with(SqlExpressionBuilder) { it[version]=version+1 } }>0,404,"Пользователь не найден"); audit(actor,"user.update",id); Users.selectAll().where { Users.id eq id }.single().user() }) }
                get("/orders") { call.admin(); val page=(call.request.queryParameters["page"]?.toIntOrNull()?:1).coerceAtLeast(1); call.respond(store.io { Orders.selectAll().orderBy(Orders.id,SortOrder.DESC).limit(50).offset((page-1L)*50).map { order(it) } }) }
                put("/orders/{id}") { val actor=call.admin(); val id=call.entityId(); val input=call.receive<StatusChange>(); call.respond(store.io { val result=changeOrder(id,input.status); audit(actor,"order.status",id); result }) }
                get("/templates") { call.admin(); call.respond(store.io { Templates.selectAll().map { template(it) } }) }
                post("/templates") { val actor=call.admin(); val input=call.receive<TemplateInput>(); call.respond(store.io { saveTemplate(input).also { audit(actor,"template.create",it.id) } }) }
                put("/templates/{id}") { val actor=call.admin(); val id=call.entityId(); val input=call.receive<TemplateInput>(); call.respond(store.io { saveTemplate(input,id).also { audit(actor,"template.update",it.id) } }) }
                delete("/templates/{id}") { val actor=call.admin(); val id=call.entityId(); store.io { Templates.deleteWhere { Templates.id eq id }; audit(actor,"template.delete",id) }; call.respond(Health("ok")) }
                get("/audit") {
                    call.admin();val page=(call.request.queryParameters["page"]?.toIntOrNull()?:1).coerceIn(1,100000)
                    call.respond(store.io { Audit.selectAll().orderBy(Audit.id,SortOrder.DESC).limit(100).offset((page-1L)*100).map { AuditEvent(it[Audit.id],it[Audit.actorId],it[Audit.action],it[Audit.target],it[Audit.createdAt]) } })
                }
                get("/rules") { call.admin(); call.respond(store.io { rules() }) }
                post("/rules") { val actor=call.admin(); val r=call.receive<Rule>(); call.respond(store.io { saveRule(r).also { audit(actor,"rule.create",it.id) } }) }
                put("/rules/{id}") { val actor=call.admin(); val id=call.entityId(); val r=call.receive<Rule>(); call.respond(store.io { saveRule(r.copy(id=id)).also { audit(actor,"rule.update",it.id) } }) }
                delete("/rules/{id}") { val actor=call.admin(); val id=call.entityId(); store.io { Rules.deleteWhere { Rules.id eq id }; audit(actor,"rule.delete",id) }; call.respond(Health("ok")) }
                post("/categories") { val actor=call.admin(); val c=call.receive<Category>(); need(c.id.matches(Regex("[a-z][a-z0-9_]{1,39}")) && c.name.length in 1..100,message="Проверьте код и название категории"); store.io { Categories.insert { it[id]=c.id; it[name]=c.name }; audit(actor,"category.create",c.id) }; call.respond(c) }
                put("/categories/{id}") { val actor=call.admin(); val id=call.parameters["id"]!!; val c=call.receive<Category>(); need(c.name.length in 1..100,message="Укажите название"); store.io { need(Categories.update({Categories.id eq id}) { it[name]=c.name }>0,404,"Категория не найдена"); audit(actor,"category.update",id) }; call.respond(c.copy(id=id)) }
                delete("/categories/{id}") { val actor=call.admin(); val id=call.parameters["id"]!!; store.io { need(id !in coreSlots && id!="other",409,"Базовую категорию удалить нельзя"); need(Products.selectAll().where { Products.category eq id }.count()==0L,409,"В категории есть товары"); need(Rules.selectAll().where { (Rules.leftCategory eq id) or (Rules.rightCategory eq id) }.count()==0L,409,"Категория используется в правилах"); Categories.deleteWhere { Categories.id eq id }; audit(actor,"category.delete",id) }; call.respond(Health("ok")) }
            }
        }
    }
}
fun saveRule(r:Rule):Rule {
    need(r.name.length in 1..200 && r.leftKey.matches(Regex("[a-zA-Z0-9_]{1,100}")) && r.rightKey.matches(Regex("[a-zA-Z0-9_]{1,100}")) && r.operator in listOf("equal","contains","gte","lte"),message="Проверьте правило")
    need(Categories.selectAll().where { Categories.id inList listOf(r.leftCategory,r.rightCategory) }.count()==listOf(r.leftCategory,r.rightCategory).distinct().size.toLong(),message="Категория правила не найдена")
    fun fill(b:org.jetbrains.exposed.sql.statements.UpdateBuilder<*>) { b[Rules.name]=r.name; b[Rules.leftCategory]=r.leftCategory; b[Rules.leftKey]=r.leftKey; b[Rules.rightCategory]=r.rightCategory; b[Rules.rightKey]=r.rightKey; b[Rules.operator]=r.operator; b[Rules.enabled]=r.enabled }
    val id=if(r.id==0L) Rules.insert { fill(it) }[Rules.id] else { need(Rules.update({Rules.id eq r.id}) { fill(it) }>0,404,"Правило не найдено"); r.id }
    return r.copy(id=id)
}
