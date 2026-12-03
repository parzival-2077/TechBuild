package techbuild

import kotlin.test.*
import kotlinx.serialization.json.*

class CompatibilityTest {
    private fun p(c:String,vararg values:Pair<String,Any>)=Product(id=c.hashCode().toLong(),category=c,name=c,price=10000,specs=buildJsonObject { values.forEach { (k,v) -> when(v) { is Number->put(k,v);is List<*>->put(k,JsonArray(v.map { JsonPrimitive(it.toString()) }));else->put(k,v.toString()) } } })
    private val base=listOf(p("cpu","socket" to "AM5","family" to "Raphael","power_w" to 120),p("motherboard","socket" to "AM5","memory_type" to "DDR5","form_factor" to "ATX","chipset" to "B650","cpu_families" to listOf("Raphael"),"max_memory_gb" to 128,"memory_slots" to 4,"m2_slots" to 2,"m2_formats" to listOf("2280")),p("ram","memory_type" to "DDR5","capacity_gb" to 32,"modules" to 2),p("gpu","length_mm" to 300,"power_w" to 250,"recommended_psu_w" to 650),p("psu","power_w" to 750),p("case","motherboard_formats" to listOf("ATX"),"max_gpu_mm" to 330,"max_cooler_mm" to 170),p("storage","interface" to "NVMe","m2_format" to "2280"),p("cooler","sockets" to listOf("AM5"),"height_mm" to 155,"tdp_w" to 200))
    private fun change(c:String,vararg kv:Pair<String,Any>)=base.filter { it.category!=c }+p(c,*kv)
    @Test fun compatibleAndPower() { val v=validateBuild(base);assertTrue(v.compatible);assertEquals(445,v.watts);assertEquals(650,v.recommendedWatts);assertEquals(80000,v.total) }
    @Test fun wrongSocket() { assertTrue(validateBuild(change("cpu","socket" to "LGA1700")).errors.any { "Сокет" in it }) }
    @Test fun wrongRam() { assertTrue(validateBuild(change("ram","memory_type" to "DDR4")).errors.isNotEmpty()) }
    @Test fun insufficientPsu() { assertTrue(validateBuild(change("psu","power_w" to 400)).errors.isNotEmpty()) }
    @Test fun tooLongGpu() { assertTrue(validateBuild(change("gpu","length_mm" to 400)).errors.isNotEmpty()) }
    @Test fun missingComponent() { assertFalse(validateBuild(base.filter { it.category!="cooler" }).complete) }
    @Test fun unknownPower() { val v=validateBuild(change("gpu"));assertNull(v.watts);assertNull(v.recommendedWatts);assertFalse(v.compatible) }
    @Test fun duplicateSlot() { assertTrue(validateBuild(base+base.first()).errors.isNotEmpty()) }
    @Test fun wrongM2() { assertTrue(validateBuild(change("storage","interface" to "NVMe","m2_format" to "22110")).errors.isNotEmpty()) }
    @Test fun chipsetFamily() { assertTrue(validateBuild(change("motherboard","socket" to "AM5","cpu_families" to listOf("Granite Ridge"),"chipset" to "B650")).errors.any { "семейство" in it }) }
    @Test fun dynamicRule() { assertTrue(validateBuild(base,listOf(Rule(name="Ошибка",leftCategory="cpu",leftKey="socket",rightCategory="ram",rightKey="memory_type"))).errors.contains("Ошибка")) }
    @Test fun containsRule() { assertTrue(validateBuild(base,listOf(Rule(name="Корпус",leftCategory="motherboard",leftKey="form_factor",rightCategory="case",rightKey="motherboard_formats",operator="contains"))).compatible) }
    @Test fun archivedProduct() { assertFalse(validateBuild(base.map { if(it.category=="cpu")it.copy(active=false) else it }).compatible) }
    @Test fun recommendationUsesRealCompatibleStock() {
        val available=base.map { it.copy(stock=1) }
        val result=recommend(available,RecommendationInput(100000,"gaming"),emptyList())
        assertEquals(8,result.products.size);assertTrue(result.validation!!.compatible)
        assertTrue(result.products.all { it.stock>0 });assertTrue(requireNotNull(result.validation).total<=100000)
    }
    @Test fun recommendationRejectsTooSmallBudget() {
        val result=recommend(base.map { it.copy(stock=1) },RecommendationInput(100,"work"),emptyList())
        assertTrue(result.products.isEmpty())
    }
}
