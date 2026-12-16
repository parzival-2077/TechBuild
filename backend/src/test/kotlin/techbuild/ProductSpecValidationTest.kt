package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class ProductSpecValidationTest {
    private fun field(category:String,key:String)=productSpecFields(category).single { it.key==key }
    @Test fun m2FormatsAreRequiredOnlyWhenTheBoardHasM2Slots() {
        val field=field("motherboard","m2_formats")
        assertFalse(specFieldRequired("motherboard",field,mapOf("m2_slots" to "0")))
        assertTrue(specFieldRequired("motherboard",field,mapOf("m2_slots" to "1")))
    }
    @Test fun nvmeRequiresLengthButSataDoesNot() {
        val field=field("storage","m2_format")
        assertTrue(specFieldRequired("storage",field,mapOf("interface" to " nvme ")))
        assertFalse(specFieldRequired("storage",field,mapOf("interface" to "SATA")))
    }
    @Test fun zeroIsAllowedForPortCountsButNotForPower() {
        assertEquals(0.0,readSpecValue(field("motherboard","m2_slots"),"0")!!.jsonPrimitive.double)
        assertEquals(0.0,readSpecValue(field("motherboard","sata_ports"),"0")!!.jsonPrimitive.double)
        assertFailsWith<IllegalArgumentException> { readSpecValue(field("psu","power_w"),"0") }
    }
    @Test fun countsMustBeIntegersEvenThoughDimensionsMayBeFractional() {
        for((category,key) in listOf("ram" to "modules","motherboard" to "memory_slots","motherboard" to "m2_slots","motherboard" to "sata_ports")) {
            assertFailsWith<IllegalArgumentException> { readSpecValue(field(category,key),"1.5") }
        }
        assertEquals(155.5,readSpecValue(field("cooler","height_mm"),"155,5")!!.jsonPrimitive.double)
    }
    @Test fun nonFiniteAndMalformedNumericInputIsRejected() {
        for(value in listOf("NaN","Infinity","-Infinity","1e309","-1","twelve")) {
            assertFailsWith<IllegalArgumentException>(value) { readSpecValue(field("gpu","power_w"),value) }
        }
    }
    @Test fun blankOptionalValuesAreRemovedRatherThanSerializedAsEmptyStrings() {
        assertNull(readSpecValue(field("psu","length_mm")," \t "))
        assertEquals("",specInput(null));assertEquals("",specInput(JsonNull))
    }
    @Test fun socketAndFormFactorAliasesAreNormalizedAtTheFormBoundary() {
        assertEquals("LGA1700",readSpecValue(field("cpu","socket")," Intel LGA 1700 ")!!.jsonPrimitive.content)
        assertEquals("Micro-ATX",readSpecValue(field("motherboard","form_factor"),"mATX")!!.jsonPrimitive.content)
        assertEquals("DDR5",readSpecValue(field("ram","memory_type"),"ddr5")!!.jsonPrimitive.content)
    }
    @Test fun repeatedSocketEntriesAreDeduplicatedAcrossSeparators() {
        val value=readSpecValue(field("cooler","sockets"),"AMD AM5; AM5\nIntel LGA 1700, LGA1700")!!
        assertEquals(listOf("AM5","LGA1700"),value.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("AM5, LGA1700",specInput(value))
    }
    @Test fun unsupportedStorageInterfaceIsRejected() {
        assertFailsWith<IllegalArgumentException> { readSpecValue(field("storage","interface"),"USB") }
        assertTrue(specFormIssues("storage",mapOf("interface" to "USB")).isNotEmpty())
    }
    @Test fun anUnknownCategoryDoesNotInventRequiredHardwareFields() {
        assertTrue(productSpecFields("monitor").isEmpty());assertTrue(specFormIssues("monitor",emptyMap()).isEmpty())
    }
}
