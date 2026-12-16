package techbuild

import kotlinx.serialization.json.*

internal object BuildFixtures {
    fun product(category:String,id:Long,vararg values:Pair<String,Any>):Product = Product(
        id=id,category=category,name="$category-$id",price=10_000,stock=10,
        specs=buildJsonObject { values.forEach { (key,value) -> put(key,element(value)) } }
    )
    private fun element(value:Any):JsonElement=when(value) {
        is Number->JsonPrimitive(value)
        is Boolean->JsonPrimitive(value)
        is List<*>->JsonArray(value.map { element(requireNotNull(it)) })
        else->JsonPrimitive(value.toString())
    }
    fun withSpecs(product:Product,vararg values:Pair<String,Any>):Product = product.copy(
        specs=JsonObject(product.specs+values.associate { it.first to element(it.second) })
    )
    fun complete():List<Product> = listOf(
        product("cpu",1,"socket" to "AM5","family" to "Raphael","power_w" to 120),
        product("motherboard",2,"socket" to "AM5","chipset" to "B650","cpu_families" to listOf("Raphael"),"memory_type" to "DDR5","form_factor" to "ATX","max_memory_gb" to 128,"memory_slots" to 4,"m2_slots" to 2,"m2_formats" to listOf("2280"),"sata_ports" to 4),
        product("ram",3,"memory_type" to "DDR5","capacity_gb" to 32,"modules" to 2),
        product("gpu",4,"power_w" to 250,"length_mm" to 300,"recommended_psu_w" to 650),
        product("psu",5,"power_w" to 750),
        product("case",6,"motherboard_formats" to listOf("ATX"),"max_gpu_mm" to 330,"max_cooler_mm" to 170),
        product("storage",7,"interface" to "NVMe","m2_format" to "2280"),
        product("cooler",8,"sockets" to listOf("AM5"),"height_mm" to 155,"tdp_w" to 220)
    )
    fun changed(category:String,vararg values:Pair<String,Any>):List<Product> = complete().map {
        if(it.category==category)withSpecs(it,*values) else it
    }
}
