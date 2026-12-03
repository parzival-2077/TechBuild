package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class DnsPasteTest {
    @Test fun userPsuExampleKeepsAllAttributesAndMapsCompatibility() {
        val p=parseDnsPaste(java.io.File("src/test/resources/dns-psu.txt").readText(),"cpu")
        assertEquals("psu",p.category);assertEquals("AeroCool KCAS PLUS 600W",p.name);assertEquals("AeroCool",p.brand)
        assertEquals(600,p.specs["power_w"]!!.jsonPrimitive.int)
        assertEquals(140,p.specs["length_mm"]!!.jsonPrimitive.int)
        assertEquals("ATX",p.specs["form_factor"]!!.jsonPrimitive.content)
        assertEquals("Bronze",p.specs["efficiency"]!!.jsonPrimitive.content)
        assertEquals("550 мм",p.attributes["Длина основного кабеля питания"])
        assertEquals("активная",p.attributes["Система охлаждения"])
        assertEquals("24 мес.",p.attributes["Гарантия продавца / производителя"])
        assertEquals("12V1 50A",p.attributes["Ток по линии +12 В"])
        assertTrue(p.warnings.isEmpty(),p.warnings.toString())
        assertEquals(45,p.attributes.size)
        assertEquals(p.attributes.size,p.specs["original"]!!.jsonObject.size)
    }
    @Test fun browserTableAndColonFormatsAreAccepted() {
        val p=parseDnsPaste("Тип\tблок питания\nМодель\tAeroCool KCAS PLUS 600W\nМощность (номинал): 600 Вт\nФорм-фактор\tATX\nДлина: 140 мм")
        assertEquals("psu",p.category);assertEquals(600,p.specs["power_w"]!!.jsonPrimitive.int)
        assertEquals(140,p.specs["length_mm"]!!.jsonPrimitive.int)
    }
    @Test fun plainHeadingsAndNonBreakingSpacesDoNotConsumeProperties() {
        val p=parseDnsPaste("Общие параметры\nТип\nблок питания\nМодель\nAeroCool\nМощность (номинал)\n\u00A0600\u202FВт\nГабариты и вес\nДлина\n140 мм")
        assertEquals(600,p.specs["power_w"]!!.jsonPrimitive.int)
        assertEquals(140,p.specs["length_mm"]!!.jsonPrimitive.int)
    }
    @Test fun missingValueDoesNotStealTheNextAttribute() {
        val p=parseDnsPaste("Тип\nблок питания\nМодель\nМощность (номинал)\n600 Вт")
        assertNull(p.name);assertEquals(600,p.specs["power_w"]!!.jsonPrimitive.int)
        assertTrue(p.warnings.any { "Модель" in it })
    }
    @Test fun duplicateConflictingValuesProduceWarning() {
        val p=parseDnsPaste("Мощность (номинал)\n500 Вт\nМощность (номинал)\n600 Вт","psu")
        assertEquals(600,p.specs["power_w"]!!.jsonPrimitive.int)
        assertTrue(p.warnings.any { "Повторяется" in it })
    }
    @Test fun pastedPowerIsNeverInferredFromTwelveVoltCurrentOrCableLength() {
        val p=parseDnsPaste("Тип\nблок питания\nМодель\nPSU 600\nМощность по линии 12 В\n550 Вт\nДлина основного кабеля питания\n600 мм")
        assertNull(p.specs["power_w"]);assertNull(p.specs["length_mm"])
    }
    @Test fun allCategoriesUseTheSameNormalizationAsFileImport() {
        val samples=mapOf(
            "cpu" to "Тип\nпроцессор\nСокет\nAM5\nЯдро\nRaphael\nМаксимальное тепловыделение\n65 Вт",
            "gpu" to "Тип\nвидеокарта\nПотребляемая мощность\n115 Вт\nДлина видеокарты\n199 мм\nРекомендуемый блок питания\n550 Вт",
            "ram" to "Тип\nоперативная память\nТип памяти\nDDR5\nСуммарный объем памяти всего комплекта\n32 ГБ\nКоличество модулей в комплекте\n2 шт",
            "cooler" to "Тип\nкулер для процессора\nСокет\nAM4, AM5, LGA1700\nВысота\n155 мм\nРассеиваемая мощность\n220 Вт",
            "case" to "Тип\nкорпус\nФорм-фактор совместимых плат\nATX, Micro-ATX\nМаксимальная длина устанавливаемой видеокарты\n400 мм\nМаксимальная высота процессорного кулера\n170 мм",
            "storage" to "Тип\nSSD накопитель\nФизический интерфейс\nPCIe 4.0 x4\nФорм-фактор\n2280",
            "motherboard" to "Тип\nматеринская плата\nСокет\nAM5\nТип поддерживаемой памяти\nDDR5\nЧипсет AMD\nB650\nСовместимые ядра процессоров AMD\nRaphael, Phoenix\nКоличество слотов памяти\n4"
        )
        for((category,text) in samples) {
            val p=parseDnsPaste(text)
            assertEquals(category,p.category)
            assertEquals(normalizedAttributes(category,p.attributes),p.specs)
        }
    }
    @Test fun unknownOptionalAttributeIsPreserved() {
        val p=parseDnsPaste("Тип\nблок питания\nМодель\nTest\nОсобый параметр\nПроизвольное значение")
        assertEquals("Произвольное значение",p.specs["original"]!!.jsonObject["Особый параметр"]!!.jsonPrimitive.content)
    }
    @Test fun maliciousOrHugeInputIsNotExecuted() {
        val p=parseDnsPaste("Тип\nблок питания\nМодель\n<script>alert(1)</script>")
        assertEquals("<script>alert(1)</script>",p.name)
        assertFailsWith<IllegalArgumentException> { parseDnsPaste("x".repeat(60001)) }
        assertFailsWith<IllegalArgumentException> { parseDnsPaste("  ") }
    }
    @Test fun structuredFieldsRejectInvalidNumbersAndNormalizeLists() {
        val psu=productSpecFields("psu").first { it.key=="power_w" }
        assertFailsWith<IllegalArgumentException> { readSpecValue(psu,"NaN") }
        assertFailsWith<IllegalArgumentException> { readSpecValue(psu,"-600") }
        val list=productSpecFields("case").first { it.key=="motherboard_formats" }
        assertEquals(listOf("ATX","Micro-ATX"),readSpecValue(list,"atx; micro-atx; atx")!!.jsonArray.map { it.jsonPrimitive.content })
        assertFailsWith<IllegalArgumentException> { readSpecValue(list,",") }
    }
    @Test fun incompletePsuIsIdentifiedBeforeSave() {
        assertTrue(specFormIssues("psu",mapOf("power_w" to "600","form_factor" to "ATX")).isEmpty())
        assertTrue(specFormIssues("psu",mapOf("form_factor" to "ATX")).any { "мощность" in it })
        assertEquals("NVMe",readSpecValue(productSpecFields("storage").first { it.key=="interface" },"nvme")!!.jsonPrimitive.content)
        assertTrue(specFormIssues("storage",mapOf("interface" to "NVMe")).any { "M.2" in it })
    }
}
