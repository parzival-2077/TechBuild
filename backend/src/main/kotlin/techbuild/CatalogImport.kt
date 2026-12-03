package techbuild

import kotlinx.serialization.json.*

fun importedProducts(raw: JsonArray): Pair<List<Product>,List<String>> {
    require(raw.size<=20000) { "Не более 20000 товаров за импорт" }
    val warnings=mutableListOf<String>()
    val items=raw.mapIndexedNotNull { index, element ->
        val o=element.jsonObject
        fun str(k:String)=o[k]?.jsonPrimitive?.contentOrNull?:""
        val id=str("id"); val name=str("name")
        if(id.isBlank() || name.isBlank()) { warnings += "Пропущена запись ${index+1}: отсутствует id или название; исходные данные сохранены в файле"; return@mapIndexedNotNull null }
        val categoryText=(o["categories"] as? JsonArray)?.lastOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull?:""
        val category=when { categoryText.contains("Видеокарт",true)->"gpu"; categoryText.contains("Процессор",true)->"cpu"; categoryText.contains("Материн",true)->"motherboard"; categoryText.contains("память",true)->"ram"; categoryText.contains("Корпус",true)->"case"; categoryText.contains("накопител",true)||categoryText.contains("диск",true)->"storage"; categoryText.contains("питания",true)->"psu"; categoryText.contains("охлажд",true)||categoryText.contains("Кулер",true)->"cooler"; else->"other" }
        val attrs=linkedMapOf<String,String>()
        (o["characteristics"] as? JsonObject)?.values?.forEach { group -> (group as? JsonArray)?.forEach { c -> val x=c.jsonObject; val key=x["title"]?.jsonPrimitive?.contentOrNull; val value=x["value"]?.jsonPrimitive?.contentOrNull; if(key!=null && value!=null) attrs[key]=value } }
        val specs=normalizedAttributes(category,attrs).toMutableMap()
        specs["source_url"]=JsonPrimitive(str("url")); specs["source_updated"]=JsonPrimitive(str("last_updated"))
        val original=o["price_original"]?.jsonPrimitive?.doubleOrNull?:0.0
        val discount=o["price_discounted"]?.jsonPrimitive?.doubleOrNull?:0.0
        require(original.isFinite() && discount.isFinite() && original>=0 && discount>=0) { "Некорректная цена $id" }
        val sourcePrice=kotlin.math.round((if(discount>0) discount else original)*100).toLong()
        val price=catalogPrice(id,sourcePrice)
        if(sourcePrice==0L && price>0) specs["price_source"]=JsonPrimitive("coursework")
        if(category=="other") warnings += "Категория не определена: $name"
        if(attrs.isEmpty()) warnings += "Нет характеристик: $name"
        Product(category=category,name=name,brand=str("brand_name"),description=str("description"),price=price,stock=0,image=(o["images"] as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull?:"",specs=JsonObject(specs),sourceId=id).let(::enrichProduct)
    }
    require(items.map { it.sourceId }.distinct().size==items.size) { "Повторяющиеся id в файле" }
    return items to warnings
}
