package techbuild

import kotlinx.serialization.json.*

enum class SpecKind { TEXT, NUMBER, LIST }
data class SpecField(val key:String,val label:String,val kind:SpecKind=SpecKind.TEXT,val required:Boolean=true,val hint:String="",val allowZero:Boolean=false)
fun productSpecFields(category:String):List<SpecField> {
    fun text(k:String,l:String,required:Boolean=true,hint:String="")=SpecField(k,l,required=required,hint=hint)
    fun number(k:String,l:String,required:Boolean=true,hint:String="",zero:Boolean=false)=SpecField(k,l,SpecKind.NUMBER,required,hint,zero)
    fun list(k:String,l:String,required:Boolean=true,hint:String="")=SpecField(k,l,SpecKind.LIST,required,hint)
    return when(category) {
        "cpu" -> listOf(text("socket","Сокет",hint="AM5, AM4, LGA1700"),text("family","Семейство / ядро",hint="Raphael, Alder Lake"),number("power_w","Мощность для расчёта, Вт"),list("supported_ram_types","Поддерживаемая память",false,"DDR4, DDR5"))
        "motherboard" -> listOf(text("socket","Сокет"),text("chipset","Чипсет"),text("memory_type","Тип памяти",hint="DDR4 или DDR5"),text("form_factor","Форм-фактор",hint="ATX, Micro-ATX, Mini-ITX"),list("cpu_families","Поддерживаемые семейства CPU",hint="Raphael, Phoenix, Granite Ridge"),number("memory_slots","Слотов памяти"),number("max_memory_gb","Максимум памяти, ГБ"),number("m2_slots","Слотов M.2",zero=true),list("m2_formats","Размеры M.2",false,"2242, 2260, 2280, 22110"),number("sata_ports","Портов SATA",zero=true))
        "ram" -> listOf(text("memory_type","Тип памяти",hint="DDR4 или DDR5"),number("capacity_gb","Объём всего комплекта, ГБ"),number("modules","Модулей в комплекте"),number("frequency_mhz","Частота, МГц / MT/s",false),text("form_factor","Форм-фактор",false,"DIMM"))
        "gpu" -> listOf(number("power_w","Потребляемая мощность, Вт"),number("length_mm","Длина видеокарты, мм"),number("recommended_psu_w","Рекомендуемый БП, Вт"))
        "psu" -> listOf(number("power_w","Номинальная мощность, Вт"),text("form_factor","Форм-фактор",hint="ATX, SFX"),number("length_mm","Длина БП, мм",false),text("efficiency","Сертификат 80 PLUS",false,"Bronze, Gold, Platinum"))
        "cooler" -> listOf(list("sockets","Поддерживаемые сокеты",hint="AM4, AM5, LGA1700"),number("tdp_w","Рассеиваемая мощность, Вт"),number("height_mm","Высота кулера, мм"))
        "case" -> listOf(list("motherboard_formats","Форм-факторы плат",hint="ATX, Micro-ATX, Mini-ITX"),number("max_gpu_mm","Максимальная длина GPU, мм"),number("max_cooler_mm","Максимальная высота кулера, мм"),list("psu_formats","Форм-факторы БП",false,"ATX, SFX"),number("max_psu_mm","Максимальная длина БП, мм",false))
        "storage" -> listOf(text("interface","Интерфейс",hint="NVMe или SATA"),text("m2_format","Размер M.2 (для NVMe)",false,"2280"),text("form_factor","Форм-фактор",false,"3.5, 2.5, M.2"))
        else -> emptyList()
    }
}
fun specInput(value:JsonElement?):String = when(value) {
    null,JsonNull -> ""
    is JsonArray -> value.joinToString(", ") { (it as? JsonPrimitive)?.content?:it.toString() }
    is JsonPrimitive -> value.content
    else -> value.toString()
}
fun specFieldRequired(category:String,field:SpecField,values:Map<String,String>):Boolean = field.required ||
    (category=="storage" && field.key=="m2_format" && values["interface"]?.trim()?.uppercase()=="NVME") ||
    (category=="motherboard" && field.key=="m2_formats" && (values["m2_slots"]?.toDoubleOrNull()?:0.0)>0)
private fun canonicalFormFactor(value:String):String = when(value.uppercase().replace(" ","")) {
    "ATX","STANDARD-ATX" -> "ATX"
    "MATX","MICROATX","MICRO-ATX" -> "Micro-ATX"
    "ITX","MINI-ITX","MINIITX" -> "Mini-ITX"
    else -> value.uppercase()
}
fun readSpecValue(field:SpecField,input:String):JsonElement? {
    val value=input.trim()
    if(value.isBlank()) return null
    return when(field.kind) {
        SpecKind.TEXT -> JsonPrimitive(when(field.key) {
            "memory_type" -> value.uppercase()
            "interface" -> when(value.uppercase()) { "NVME"->"NVMe";"SATA"->"SATA";else->throw IllegalArgumentException("Интерфейс: укажите NVMe или SATA") }
            "socket" -> value.uppercase().replace(" ","").removePrefix("INTEL").removePrefix("AMD")
            "form_factor" -> canonicalFormFactor(value)
            else -> value
        })
        SpecKind.LIST -> {
            val parts=value.split(Regex("[,;\\n]+" )).map(String::trim).filter(String::isNotEmpty).map { part ->
                when(field.key) {
                    "sockets" -> part.uppercase().replace(" ","").removePrefix("INTEL").removePrefix("AMD")
                    "supported_ram_types" -> part.uppercase()
                    "motherboard_formats","psu_formats" -> canonicalFormFactor(part)
                    else -> part
                }
            }.distinct()
            require(parts.isNotEmpty()) { "${field.label}: укажите хотя бы одно значение" }
            JsonArray(parts.map(::JsonPrimitive))
        }
        SpecKind.NUMBER -> {
            val number=value.replace(',','.').toDoubleOrNull()
            require(number!=null && number.isFinite() && (if(field.allowZero) number>=0 else number>0)) { "${field.label}: введите ${if(field.allowZero) "неотрицательное" else "положительное"} число" }
            if(field.key in setOf("modules","memory_slots","m2_slots","sata_ports")) require(number%1.0==0.0) { "${field.label}: нужно целое число" }
            JsonPrimitive(number)
        }
    }
}
fun specFormIssues(category:String,values:Map<String,String>):List<String> = productSpecFields(category).mapNotNull { field ->
    val value=values[field.key].orEmpty()
    if(value.isBlank()) { if(specFieldRequired(category,field,values)) "Заполните: ${field.label}" else null }
    else try { readSpecValue(field,value);null } catch(e:IllegalArgumentException) { e.message }
}

/** Same mapping is used by the file importer and the clipboard form. Unmapped attributes remain in original. */
fun normalizedAttributes(category:String,attrs:Map<String,String>):JsonObject {
    val specs=linkedMapOf<String,JsonElement>()
    fun field(key:String,vararg titles:String) { titles.firstNotNullOfOrNull { attrs[it] }?.takeIf { it.isNotBlank() }?.let { specs[key]=JsonPrimitive(it) } }
    fun number(key:String,vararg titles:String) { titles.firstNotNullOfOrNull { attrs[it] }?.let { Regex("[0-9]+(?:[.,][0-9]+)?").find(it)?.value?.replace(',','.')?.toDoubleOrNull()?.takeIf { number -> number.isFinite() } }?.let { specs[key]=if(it%1.0==0.0)JsonPrimitive(it.toLong()) else JsonPrimitive(it) } }
    fun list(key:String,vararg titles:String) { titles.firstNotNullOfOrNull { attrs[it] }?.let { text -> specs[key]=JsonArray(text.split(Regex("[,;\\n]+" )).map(String::trim).filter(String::isNotEmpty).map(::JsonPrimitive)) } }
    field("socket","Сокет"); field("memory_type","Тип поддерживаемой памяти","Тип памяти")
    field("form_factor","Форм-фактор"); field("family","Ядро","Кодовое название"); field("chipset","Чипсет AMD","Чипсет Intel","Чипсет")
    listOfNotNull(attrs["Совместимые ядра процессоров AMD"],attrs["Совместимые ядра процессоров Intel"])
        .joinToString(",").takeIf { it.isNotBlank() }?.let { specs["cpu_families"]=JsonArray(it.split(',').map { JsonPrimitive(it.trim()) }) }
    when(category) {
        "cpu" -> { number("power_w","Максимальное тепловыделение","Тепловыделение (TDP)","Базовое тепловыделение");list("supported_ram_types","Тип поддерживаемой памяти") }
        "gpu" -> { number("power_w","Потребляемая мощность");number("length_mm","Длина видеокарты","Длина");number("recommended_psu_w","Рекомендуемый блок питания") }
        "ram" -> { number("capacity_gb","Суммарный объем памяти всего комплекта","Объем памяти");number("modules","Количество модулей в комплекте");number("frequency_mhz","Тактовая частота","Частота") }
        "motherboard" -> {
            number("max_memory_gb","Максимальный объем памяти");number("memory_slots","Количество слотов памяти");number("m2_slots","Количество разъемов M.2");number("sata_ports","Количество портов SATA")
            val formats=Regex("22(?:30|42|60|80|110)").findAll(attrs.filterKeys { it.startsWith("Разъемы M.2") }.values.joinToString()).map { it.value }.toSet()
            if(formats.isNotEmpty()) specs["m2_formats"]=JsonArray(formats.map(::JsonPrimitive))
        }
        "storage" -> {
            val intf=attrs["Физический интерфейс"]?:attrs["Интерфейс"]?:""
            if(intf.contains("PCIe",true)||intf.contains("NVMe",true)) specs["interface"]=JsonPrimitive("NVMe") else if(intf.contains("SATA",true)) specs["interface"]=JsonPrimitive("SATA")
            field("m2_format","Форм-фактор")
        }
        "psu" -> { number("power_w","Мощность (номинал)","Мощность");number("length_mm","Длина");field("efficiency","Сертификат 80 PLUS") }
        "case" -> { number("max_gpu_mm","Максимальная длина устанавливаемой видеокарты");number("max_cooler_mm","Максимальная высота процессорного кулера");number("max_psu_mm","Максимальная длина блока питания");list("motherboard_formats","Форм-фактор совместимых плат");list("psu_formats","Форм-фактор совместимых блоков питания") }
        "cooler" -> { number("height_mm","Высота","Высота кулера");number("tdp_w","Рассеиваемая мощность","Максимальная рассеиваемая мощность","Тепловыделение (TDP)");list("sockets","Сокет","Поддерживаемые сокеты","Совместимые сокеты") }
    }
    specs["original"]=JsonObject(attrs.mapValues { JsonPrimitive(it.value) })
    return JsonObject(specs)
}
