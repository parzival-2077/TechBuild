package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class ComponentSelectionTest {
    private fun product(category:String,id:Long=1,vararg specs:Pair<String,Any>) = Product(id,category,"Part ${id.toString().padStart(3,'0')}",price=100,stock=10,specs=buildJsonObject {
        specs.forEach { (key,value) -> when(value) {
            is Number -> put(key,value)
            is List<*> -> put(key,JsonArray(value.map { JsonPrimitive(it.toString()) }))
            else -> put(key,value.toString())
        } }
    })
    private val cpu=product("cpu",10,"socket" to "AM5","family" to "Raphael","power_w" to 120)
    private fun board(id:Long,socket:String="AM5")=product("motherboard",id,"socket" to socket,"family" to "Raphael","chipset" to "B650","cpu_families" to listOf("Raphael"),"memory_type" to "DDR5","max_memory_gb" to 128,"memory_slots" to 4)
    @Test fun socketFilterRunsBeforePagination() {
        val candidates=(1L..30L).map { board(it,if(it<=20) "AM4" else "AM5") }
        val r=componentPage(candidates,listOf(cpu),emptyList(),ComponentQuery("motherboard",size=4,page=2))
        assertEquals(10,r.total);assertEquals(3,r.pages);assertEquals(20,r.hiddenConflicts)
        assertEquals(listOf(25L,26L,27L,28L),r.items.map { it.product.id })
    }
    @Test fun replacementDoesNotCompareAgainstOldSlot() {
        val r=componentPage(listOf(board(2)),listOf(cpu,board(3,"AM4")),emptyList(),ComponentQuery("motherboard"))
        assertEquals(1,r.total);assertTrue(r.items.single().errors.isEmpty())
    }
    @Test fun memoryMustMatchSelectedMotherboard() {
        val ram=product("ram",4,"memory_type" to "DDR4","modules" to 2,"capacity_gb" to 16)
        val r=componentPage(listOf(ram),listOf(board(2)),emptyList(),ComponentQuery("ram"))
        assertEquals(0,r.total);assertEquals(1,r.hiddenConflicts)
    }
    @Test fun unknownDataRequiresExplicitOptIn() {
        val unknown=product("motherboard",2,"socket" to "AM5")
        val strict=componentPage(listOf(unknown),listOf(cpu),emptyList(),ComponentQuery("motherboard"))
        assertEquals(0,strict.total);assertEquals(1,strict.hiddenUnknown)
        val loose=componentPage(listOf(unknown),listOf(cpu),emptyList(),ComponentQuery("motherboard",includeUnknown=true))
        assertEquals(1,loose.total);assertTrue(loose.items.single().warnings.isNotEmpty())
    }
    @Test fun diagnosticsIdentifyBothConflictingSlots() {
        val r=validateBuild(listOf(cpu,board(2,"AM4")))
        assertTrue(r.conflictCategories.containsAll(listOf("cpu","motherboard")))
    }
    @Test fun allModeRetainsConflictReasons() {
        val r=componentPage(listOf(board(2,"AM4")),listOf(cpu),emptyList(),ComponentQuery("motherboard",compatibleOnly=false))
        assertEquals(1,r.total);assertTrue(r.items.single().errors.any { "Сокет" in it })
    }
    @Test fun unrelatedOldConflictDoesNotHideCompatiblePart() {
        val ram=product("ram",3,"memory_type" to "DDR5","modules" to 2,"capacity_gb" to 16)
        val r=componentPage(listOf(ram),listOf(cpu,board(2,"AM4")),emptyList(),ComponentQuery("ram"))
        assertEquals(1,r.total)
    }
    @Test fun powerAndCoolerFiltersUseSelectedParts() {
        val gpu=product("gpu",3,"power_w" to 250)
        val psus=listOf(product("psu",4,"power_w" to 400),product("psu",5,"power_w" to 750))
        assertEquals(listOf(5L),componentPage(psus,listOf(cpu,gpu),emptyList(),ComponentQuery("psu")).items.map { it.product.id })
        val coolers=listOf(product("cooler",6,"sockets" to listOf("AM5"),"tdp_w" to 65),product("cooler",7,"sockets" to listOf("AM5"),"tdp_w" to 220))
        assertEquals(listOf(7L),componentPage(coolers,listOf(cpu),emptyList(),ComponentQuery("cooler")).items.map { it.product.id })
    }
    @Test fun customRulesAndInventoryAreApplied() {
        val candidates=listOf(board(2).copy(stock=0),board(3))
        val rule=Rule(name="Сокет",leftCategory="cpu",leftKey="socket",rightCategory="motherboard",rightKey="socket",operator="equal")
        assertEquals(listOf(3L),componentPage(candidates,listOf(cpu),listOf(rule),ComponentQuery("motherboard",inStock=true)).items.map { it.product.id })
        assertEquals(0,componentPage(candidates,listOf(cpu.copy(specs=buildJsonObject { put("socket","other") })),listOf(rule),ComponentQuery("motherboard")).total)
    }
    @Test fun realCatalogCanFollowCpuBoardRamSteps() {
        val raw=wire.parseToJsonElement(java.io.File("../catalog/source.json").readText()).jsonArray
        val catalog=importedProducts(raw).first
        val cpu=catalog.first { it.category=="cpu" && it.s("socket")=="AM4" && it.s("family")=="AMD Vermeer" }
        val boards=componentPage(catalog,listOf(cpu),emptyList(),ComponentQuery("motherboard"))
        assertTrue(boards.total>0,"AM4/Vermeer should have confirmed matching boards in the actual catalogue")
        val mb=boards.items.first().product
        val ram=componentPage(catalog,listOf(cpu,mb),emptyList(),ComponentQuery("ram"))
        assertTrue(ram.total>0,"Selected motherboard should have matching memory in the actual catalogue")
        assertTrue(ram.items.all { it.product.s("memory_type")==mb.s("memory_type") })
    }

    @Test fun realIntelFamilyAliasesAndOldImportsRemainSelectable() {
        val raw=wire.parseToJsonElement(java.io.File("../catalog/source.json").readText()).jsonArray
        val catalog=importedProducts(raw).first
        val cpu=catalog.first { it.category=="cpu" && it.s("family")=="Intel Alder Lake-S" }
        val legacyBoards=catalog.filter { it.category=="motherboard" }.map { it.copy(specs=JsonObject(it.specs-"cpu_families")) }
        assertTrue(componentPage(legacyBoards,listOf(cpu),emptyList(),ComponentQuery("motherboard")).total>0)
        val refreshed=cpu.copy(specs=JsonObject(cpu.specs+mapOf("family" to JsonPrimitive("Intel Raptor Lake-R"))))
        val boards=componentPage(legacyBoards,listOf(refreshed),emptyList(),ComponentQuery("motherboard"))
        assertTrue(boards.total>0)
    }

    @Test fun am5DoesNotOfferDdr4FromTheActualCatalog() {
        val raw=wire.parseToJsonElement(java.io.File("../catalog/source.json").readText()).jsonArray
        val catalog=importedProducts(raw).first
        val cpu=catalog.first { it.category=="cpu" && it.s("socket")=="AM5" && it.s("family")=="AMD Raphael" }
        val mb=componentPage(catalog,listOf(cpu),emptyList(),ComponentQuery("motherboard")).items.first().product
        assertEquals("DDR5",mb.s("memory_type"))
        assertEquals(0,componentPage(catalog,listOf(cpu,mb),emptyList(),ComponentQuery("ram")).total)
    }

}
