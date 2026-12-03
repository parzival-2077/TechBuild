package techbuild

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import kotlin.test.*

class CatalogExtrasTest {
    private val extras = wire.decodeFromString<List<Product>>(
        checkNotNull(javaClass.getResource("/catalog-extras.json")).readText()
    )
    @Test fun extrasWorkWithCompatibilityChecks() {
        val cpu = Product(category="cpu", name="AM5 CPU", price=100,
            specs=buildJsonObject { put("socket","AM5"); put("power_w",120) })
        val gpu = Product(category="gpu", name="GPU", price=100,
            specs=buildJsonObject { put("power_w",150) })
        for (cooler in extras.filter { it.category=="cooler" }) {
            assertTrue(validateBuild(listOf(cpu,cooler)).errors.isEmpty())
            val wrongSocket=cpu.copy(specs=buildJsonObject { put("socket","unsupported"); put("power_w",120) })
            assertTrue(validateBuild(listOf(wrongSocket,cooler)).errors.any { "сокет" in it })
        }
        for (psu in extras.filter { it.category=="psu" }) {
            assertTrue(validateBuild(listOf(cpu,gpu,psu)).errors.isEmpty())
            val hotGpu=gpu.copy(specs=buildJsonObject { put("power_w",1400) })
            assertTrue(validateBuild(listOf(cpu,hotGpu,psu)).errors.any { "мощность БП" in it })
        }
    }
}
