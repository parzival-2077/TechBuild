package techbuild

import kotlinx.serialization.json.*
import kotlin.math.ceil

fun Product.s(key: String): String? = specs[key]?.let { if(it is JsonPrimitive) it.contentOrNull else null }?.takeIf { it.isNotBlank() }
private fun Product.physicalNumber(key: String): Double? = s(key)?.toDoubleOrNull()
    ?.takeIf { it.isFinite() && it>0 && it<=Int.MAX_VALUE.toDouble() }
fun Product.n(key: String): Int? = physicalNumber(key)?.toInt()?.takeIf { it>0 }
fun Product.values(key: String): List<String> = when(val x=specs[key]) { is JsonArray -> x.mapNotNull { it.jsonPrimitive.contentOrNull }; is JsonPrimitive -> x.content.split(',').map { it.trim() }; else -> emptyList() }
private fun norm(s: String) = s.uppercase().replace(" ","").replace("STANDARD-","").replace("MICRO-ATX","MATX").replace("MICROATX","MATX").replace("MINI-ITX","ITX")
private fun familyName(value:String):String = norm(value.uppercase().trim()
    .replace(Regex("^(AMD|INTEL)\\s+"),"")
    .replace("RAPTOR LAKE-R","RAPTOR LAKE REFRESH")
    .removeSuffix("-S"))
private fun Product.supportedCpuFamilies():List<String> {
    val normalized=values("cpu_families")
    if(normalized.isNotEmpty()) return normalized
    // Older imports kept Intel's list only in original; use it without overwriting admin edits.
    val original=specs["original"] as? JsonObject ?: return emptyList()
    return listOf("Совместимые ядра процессоров AMD","Совместимые ядра процессоров Intel")
        .mapNotNull { original[it]?.jsonPrimitive?.contentOrNull }
        .flatMap { it.split(',').map(String::trim) }.filter { it.isNotEmpty() }
}
fun validateBuild(products: List<Product>, rules: List<Rule> = emptyList()): Validation {
    val errors=mutableListOf<String>(); val warnings=mutableListOf<String>()
    val conflicts=linkedSetOf<String>()
    fun conflict(message:String,vararg categories:String) { errors+=message;conflicts.addAll(categories) }
    val by=products.groupBy { it.category }
    by.filter { it.value.size>1 }.forEach { (k,_) -> conflict("Выбрано несколько компонентов: ${slotNames[k] ?: k}",k) }
    val p=by.mapValues { it.value.first() }
    val missing=coreSlots.filter { it !in p }
    if(missing.isNotEmpty()) warnings += "Не выбраны: ${missing.joinToString { slotNames[it] ?: it }}"
    products.filter { !it.active }.forEach { conflict("Товар снят с продажи: ${it.name}",it.category) }
    fun equal(a:String,ak:String,b:String,bk:String,label:String) {
        val x=p[a]?:return; val y=p[b]?:return
        val av=x.s(ak); val bv=y.s(bk)
        if(av==null || bv==null) warnings += "Не заполнено поле $ak/$bk: ${slotNames[a]} и ${slotNames[b]}" else if(norm(av)!=norm(bv)) conflict("$label: $av и $bv",a,b)
    }
    fun fits(a:String,ak:String,b:String,bk:String,label:String) {
        val x=p[a]?:return; val y=p[b]?:return
        val av=x.s(ak); val bv=y.values(bk)
        if(av==null || bv.isEmpty()) warnings += "Не заполнены характеристики крепления/формата: ${slotNames[a]} и ${slotNames[b]}" else if(bv.none { norm(it)==norm(av) }) conflict(label,a,b)
    }
    fun max(a:String,ak:String,b:String,bk:String,label:String) {
        val x=p[a]?:return; val y=p[b]?:return
        // Keep sub-millimetre precision: 330.1 mm does not fit a 330 mm case.
        val av=x.physicalNumber(ak); val bv=y.physicalNumber(bk)
        if(av==null || bv==null) warnings += "Не заполнены характеристики размера/мощности: ${slotNames[a]} и ${slotNames[b]}" else if(av>bv) conflict("$label ($av > $bv)",a,b)
    }
    equal("cpu","socket","motherboard","socket","Сокет процессора не подходит к материнской плате")
    equal("ram","memory_type","motherboard","memory_type","Тип оперативной памяти не поддерживается платой")
    fits("motherboard","form_factor","case","motherboard_formats","Материнская плата не помещается в корпус")
    fits("cpu","socket","cooler","sockets","Кулер не поддерживает сокет процессора")
    max("gpu","length_mm","case","max_gpu_mm","Видеокарта не помещается в корпус")
    max("cooler","height_mm","case","max_cooler_mm","Кулер не помещается в корпус")
    max("cpu","power_w","cooler","tdp_w","Охлаждение недостаточно для процессора")
    max("ram","capacity_gb","motherboard","max_memory_gb","Объём памяти превышает предел платы")
    max("ram","modules","motherboard","memory_slots","Недостаточно слотов оперативной памяти")
    if(p["cpu"]!=null && p["motherboard"]!=null) {
        val cpu=p.getValue("cpu"); val mb=p.getValue("motherboard")
        val supported=mb.supportedCpuFamilies(); val family=cpu.s("family")
        if(family==null || supported.isEmpty() || mb.s("chipset")==null) warnings += "Чипсет и поддержка процессора/BIOS: нужны данные производителя платы"
        else if(supported.none { familyName(it)==familyName(family) }) conflict("Чипсет/BIOS платы не поддерживает семейство процессора $family","cpu","motherboard")
    }
    if(p["storage"]!=null && p["motherboard"]!=null) {
        val drive=p.getValue("storage"); val mb=p.getValue("motherboard")
        val interfaceName=drive.s("interface")
        if(interfaceName==null) warnings += "Не указан интерфейс накопителя"
        else if(interfaceName=="NVMe") { if(mb.n("m2_slots")==null) warnings += "Нет сведений о слотах M.2 платы"; fits("storage","m2_format","motherboard","m2_formats","Плата не поддерживает размер накопителя M.2") }
        else if(interfaceName=="SATA") { if(mb.n("sata_ports")==null) warnings += "Нет сведений о SATA портах платы" }
    }
    val cpuW=p["cpu"]?.physicalNumber("power_w"); val gpuW=p["gpu"]?.physicalNumber("power_w")
    // Round the estimate up, and check its range before converting the API's Int fields.
    val watts=if(cpuW!=null && gpuW!=null) ceil(cpuW+gpuW+75)
        .takeIf { it<=Int.MAX_VALUE.toDouble() }?.toInt() else null
    val recommended=watts?.let { maxOf(ceil(it*1.25/50)*50,
        ceil(p["gpu"]?.physicalNumber("recommended_psu_w")?:0.0)) }
        ?.takeIf { it<=Int.MAX_VALUE.toDouble() }?.toInt()
    if(p["cpu"]!=null && p["gpu"]!=null && watts==null) warnings += "Энергопотребление нельзя полностью рассчитать: нет мощности CPU или GPU"
    if(p["psu"]!=null) {
        val psu=p.getValue("psu").n("power_w")
        if(psu==null || recommended==null) warnings += "Недостаточно данных для проверки мощности БП"
        else if(psu<recommended) conflict("Недостаточная мощность БП: требуется от $recommended Вт","cpu","gpu","psu")
    }
    for(r in rules.filter { it.enabled }) {
        val a=p[r.leftCategory]?:continue; val b=p[r.rightCategory]?:continue
        val av=a.s(r.leftKey); val bv=b.s(r.rightKey)
        if(av==null || (bv==null && r.operator!="contains") || (r.operator=="contains" && b.values(r.rightKey).isEmpty())) { warnings += "Недостаточно данных для правила: ${r.name}"; continue }
        val leftNumber=av.toDoubleOrNull()?.takeIf { it.isFinite() }
        val rightNumber=bv?.toDoubleOrNull()?.takeIf { it.isFinite() }
        val ok=when(r.operator) {
            "equal" -> norm(av)==norm(bv!!)
            "contains" -> b.values(r.rightKey).any { norm(it)==norm(av) }
            "gte" -> leftNumber!=null && rightNumber!=null && leftNumber>=rightNumber
            "lte" -> leftNumber!=null && rightNumber!=null && leftNumber<=rightNumber
            else -> false
        }
        if(!ok) conflict(r.name,r.leftCategory,r.rightCategory)
    }
    return Validation(errors.distinct(),warnings.distinct(),products.sumOf { it.price },watts,recommended,missing.isEmpty(),conflicts.toList())
}
