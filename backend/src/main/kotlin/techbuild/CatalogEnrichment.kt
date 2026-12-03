package techbuild

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*

@Serializable data class SpecPatch(val category:String,val values:JsonObject,val replaceIf:JsonObject=JsonObject(emptyMap()))
val catalogSpecPatches:Map<String,SpecPatch> by lazy {
    wire.decodeFromString<Map<String,SpecPatch>>(
        checkNotNull(object {}.javaClass.getResource("/catalog-specs.json")).readText()
    )
}
/** Fill exact source IDs; preserve populated admin fields and only replace documented old values. */
fun enrichProduct(product:Product):Product {
    val patch=catalogSpecPatches[product.sourceId] ?: return product
    if(patch.category!=product.category) return product
    val result=product.specs.toMutableMap()
    val positiveFields=setOf("power_w","length_mm","height_mm","tdp_w","capacity_gb","modules","max_gpu_mm","max_cooler_mm","max_memory_gb","memory_slots")
    for((key,value) in patch.values) {
        val old=result[key]
        val missing=old==null || old is JsonNull || (old is JsonPrimitive && old.content.trim().lowercase() in setOf("","unknown","не указано","неизвестно","нет данных","н/д","—","-")) ||
            (old is JsonArray && old.isEmpty()) || (key in positiveFields && (old as? JsonPrimitive)?.doubleOrNull==0.0)
        if(missing || (patch.replaceIf.containsKey(key) && old==patch.replaceIf[key])) result[key]=value
    }
    return product.copy(specs=JsonObject(result))
}
