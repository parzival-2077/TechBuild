package techbuild

import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq

fun writeProduct(p: Product, id: Long? = null): Long {
    checkProduct(p)
    if(id==null) return Products.insert { fill(it,p) }[Products.id]
    require(Products.update({Products.id eq id}) { fill(it,p) }>0) { "Товар не найден" }
    return id
}
fun fill(b: org.jetbrains.exposed.sql.statements.UpdateBuilder<*>,p:Product) {
    b[Products.category]=p.category; b[Products.name]=p.name.trim(); b[Products.brand]=p.brand; b[Products.description]=p.description
    b[Products.price]=p.price; b[Products.stock]=p.stock; b[Products.image]=p.image; b[Products.specs]=p.specs; b[Products.active]=p.active; b[Products.sourceId]=p.sourceId
}
fun checkProduct(p:Product) {
    require(p.name.isNotBlank() && p.name.length<=300 && p.brand.length<=120 && p.description.length<=20000) { "Проверьте название и описание" }
    require(p.price in 0..100_000_000_00L && p.stock in 0..1_000_000) { "Некорректная цена или остаток" }
    require(p.image.length<=2000 && (p.image.isBlank() || p.image.startsWith("https://"))) { "Изображение должно иметь HTTPS-адрес" }
    require(p.specs.toString().length<=100000) { "Слишком много характеристик" }
    require(Categories.selectAll().where { Categories.id eq p.category }.count()==1L) { "Категория не существует" }
}
