package techbuild

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import kotlin.test.*

class CatalogEnrichmentTest {
    private val source=importedProducts(wire.parseToJsonElement(java.io.File("../catalog/source.json").readText()).jsonArray).first
    private val extras=wire.decodeFromString<List<Product>>(checkNotNull(javaClass.getResource("/catalog-extras.json")).readText())
    private val catalog=source+extras
    private fun extra(slug:String)=extras.first { it.sourceId=="techbuild-extra-$slug" }
    private fun item(id:String)=source.first { it.sourceId==id }
    private fun full(cpu:Product,mb:Product,ram:Product)=listOf(cpu,mb,ram,item("5438380"),extra("px1200g"),item("5432000"),item("5052347"),extra("ak620"))
    @Test fun everyCatalogueItemHasRequiredCompatibilityData() {
        val required=mapOf(
            "cpu" to listOf("socket","family","power_w"),
            "motherboard" to listOf("socket","chipset","memory_type","memory_slots","max_memory_gb","form_factor","cpu_families","m2_slots","m2_formats","sata_ports"),
            "ram" to listOf("memory_type","capacity_gb","modules"),
            "gpu" to listOf("power_w","length_mm","recommended_psu_w"),
            "case" to listOf("motherboard_formats","max_gpu_mm","max_cooler_mm"),
            "psu" to listOf("power_w"),"cooler" to listOf("height_mm","sockets","tdp_w"),"storage" to listOf("interface")
        )
        assertEquals(265,catalog.size)
        for(p in catalog) for(key in required.getValue(p.category)) {
            val value=p.specs[key]
            assertNotNull(value,"${p.name}: $key")
            assertTrue(value !is JsonNull && (value !is JsonArray || value.isNotEmpty()),"${p.name}: $key")
        }
        assertTrue(catalog.all { it.price>0 })
    }
    @Test fun everyCpuHasACompleteCompatibleConfiguration() {
        val boards=catalog.filter { it.category=="motherboard" }
        val rams=catalog.filter { it.category=="ram" }
        for(cpu in catalog.filter { it.category=="cpu" }) {
            val combinations=boards.flatMap { mb -> rams.map { ram -> validateBuild(full(cpu,mb,ram)) } }
            assertTrue(combinations.any { it.compatible },"Нет полной сборки: ${cpu.name}; ${combinations.first().errors}")
        }
    }
    @Test fun everyGpuHasACompleteCompatibleConfiguration() {
        val base=full(source.first { it.name=="Процессор AMD Ryzen 5 5600X OEM" },item("1679842"),item("5053494"))
            .filter { it.category!="case" }+item("5408771")
        for(gpu in catalog.filter { it.category=="gpu" }) {
            val result=validateBuild(base.filter { it.category!="gpu" }+gpu)
            assertTrue(result.compatible,"${gpu.name}: ${result.errors} ${result.warnings}")
        }
    }
    @Test fun oldDatabaseRecordsAreEnrichedWithoutLosingAdminEdits() {
        val empty=item("5054485").copy(specs=buildJsonObject { put("socket","LGA1700");put("custom_note","admin");put("power_w",333) })
        val result=enrichProduct(empty)
        assertEquals("LGA1700",result.s("socket"));assertEquals(333,result.n("power_w"))
        assertEquals("admin",result.s("custom_note"));assertNotNull(result.s("family"))
        assertEquals(result,enrichProduct(result))
    }
    @Test fun everyCaseFitsTheCorrectMotherboardSize() {
        val cpu=source.first { it.name=="Процессор Intel Core i3-10100 OEM" }
        for(case in catalog.filter { it.category=="case" }) {
            val result=validateBuild(full(cpu,extra("b560m-pro-vdh-wifi"),item("5053494")).filter { it.category!="case" }+case)
            assertTrue(result.compatible,"${case.name}: ${result.errors} ${result.warnings}")
        }
    }
    @Test fun sourceMetadataMakesReferencePowerEstimatesExplicit() {
        val reference=source.filter { it.s("power_basis")=="reference_tgp" }
        assertEquals(32,reference.size)
        assertTrue(reference.all { it.values("spec_sources").any { url -> "nvidia.com" in url || "amd.com" in url } })
    }
}
