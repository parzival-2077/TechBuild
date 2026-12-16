package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class CompatibilityBoundaryTest {
    @Test fun anEmptyBuildCannotBeReportedCompatible() {
        val result=validateBuild(emptyList())
        assertFalse(result.complete);assertFalse(result.compatible);assertEquals(0L,result.total)
        assertNull(result.watts);assertTrue(result.warnings.isNotEmpty());assertTrue(result.errors.isEmpty())
    }
    @Test fun exactPhysicalLimitsAreAllowed() {
        val products=BuildFixtures.complete().map {
            when(it.category) {
                "gpu"->BuildFixtures.withSpecs(it,"length_mm" to 330)
                "cooler"->BuildFixtures.withSpecs(it,"height_mm" to 170,"tdp_w" to 120)
                "ram"->BuildFixtures.withSpecs(it,"capacity_gb" to 128,"modules" to 4)
                else->it
            }
        }
        assertTrue(validateBuild(products).compatible)
    }
    @Test fun aGpuLongerThanTheCaseByAFractionOfAMillimetreIsRejected() {
        val result=validateBuild(BuildFixtures.changed("gpu","length_mm" to 330.1))
        assertTrue(result.errors.any { "Видеокарта не помещается" in it })
        assertTrue(result.conflictCategories.containsAll(listOf("gpu","case")))
    }
    @Test fun aCoolerHigherThanTheCaseByAFractionOfAMillimetreIsRejected() {
        assertTrue(validateBuild(BuildFixtures.changed("cooler","height_mm" to 170.1)).errors.any { "Кулер не помещается" in it })
    }
    @Test fun fractionalValuesThatActuallyFitAreAccepted() {
        val products=BuildFixtures.complete().map {
            when(it.category) {
                "case"->BuildFixtures.withSpecs(it,"max_gpu_mm" to 330.5,"max_cooler_mm" to 170.5)
                "gpu"->BuildFixtures.withSpecs(it,"length_mm" to 330.4)
                "cooler"->BuildFixtures.withSpecs(it,"height_mm" to 170.4)
                else->it
            }
        }
        assertTrue(validateBuild(products).compatible)
    }
    @Test fun memoryBeyondEitherCapacityOrSlotCountIsRejected() {
        for(values in listOf(arrayOf("capacity_gb" to 129),arrayOf("modules" to 5))) {
            val result=validateBuild(BuildFixtures.changed("ram",*values))
            assertFalse(result.compatible);assertTrue(result.errors.isNotEmpty())
            assertTrue(result.conflictCategories.containsAll(listOf("ram","motherboard")))
        }
    }
    @Test fun formFactorAliasesAndWhitespaceAreRecognized() {
        val products=BuildFixtures.complete().map {
            when(it.category) {
                "motherboard"->BuildFixtures.withSpecs(it,"form_factor" to "Micro-ATX","socket" to " AM5 ")
                "case"->BuildFixtures.withSpecs(it,"motherboard_formats" to listOf("mATX","Mini-ITX"))
                else->it
            }
        }
        assertTrue(validateBuild(products).compatible)
    }
    @Test fun exactPowerRoundingAndPsuBoundaryAreAccepted() {
        val products=BuildFixtures.complete().map {
            when(it.category) {
                "cpu"->BuildFixtures.withSpecs(it,"power_w" to 100)
                "gpu"->BuildFixtures.withSpecs(it,"power_w" to 145,"recommended_psu_w" to 400)
                "psu"->BuildFixtures.withSpecs(it,"power_w" to 400)
                else->it
            }
        }
        val result=validateBuild(products)
        assertEquals(320,result.watts);assertEquals(400,result.recommendedWatts);assertTrue(result.compatible)
    }
    @Test fun manufacturerPsuRecommendationTakesPrecedenceOverEstimate() {
        val result=validateBuild(BuildFixtures.changed("gpu","recommended_psu_w" to 1000))
        assertEquals(1000,result.recommendedWatts);assertFalse(result.compatible)
        assertTrue(result.conflictCategories.containsAll(listOf("cpu","gpu","psu")))
    }
    @Test fun nonFiniteOrOutOfRangePowerIsUnknownRatherThanConfirmed() {
        for(value in listOf("NaN","Infinity","1e100","-10","0")) {
            val result=validateBuild(BuildFixtures.changed("cpu","power_w" to value))
            assertNull(result.watts,"Invalid power $value must not produce an estimate")
            assertNull(result.recommendedWatts);assertFalse(result.compatible)
        }
    }
    @Test fun powerSumOverflowCannotProduceASmallValidPsuEstimate() {
        val products=BuildFixtures.complete().map {
            if(it.category in listOf("cpu","gpu"))BuildFixtures.withSpecs(it,"power_w" to Int.MAX_VALUE) else it
        }
        val result=validateBuild(products)
        assertNull(result.watts);assertNull(result.recommendedWatts);assertFalse(result.compatible)
    }
    @Test fun totalsUseLongKopecksWithoutIntOverflow() {
        val products=BuildFixtures.complete().map { it.copy(price=4_000_000_000L) }
        assertEquals(32_000_000_000L,validateBuild(products).total)
    }
    @Test fun disabledCustomRuleDoesNotCreateAnErrorOrUnknownWarning() {
        val rule=Rule(name="Disabled",leftCategory="cpu",leftKey="missing",rightCategory="ram",rightKey="missing",enabled=false)
        assertTrue(validateBuild(BuildFixtures.complete(),listOf(rule)).compatible)
    }
    @Test fun numericRulesAcceptEqualityAtBothBoundaries() {
        val products=BuildFixtures.changed("cpu","power_w" to 220)
        for(operator in listOf("gte","lte")) {
            val rule=Rule(name="Power",leftCategory="cpu",leftKey="power_w",rightCategory="cooler",rightKey="tdp_w",operator=operator)
            assertTrue(validateBuild(products,listOf(rule)).compatible)
        }
    }
    @Test fun customNumericRuleCannotConfirmInfiniteValues() {
        val products=BuildFixtures.changed("cpu","custom_metric" to "Infinity")
        val rule=Rule(name="Invalid numeric rule",leftCategory="cpu",leftKey="custom_metric",rightCategory="gpu",rightKey="power_w",operator="gte")
        assertFalse(validateBuild(products,listOf(rule)).compatible)
    }
    @Test fun explicitFamilyListOverridesLegacyOriginalAttributes() {
        val products=BuildFixtures.complete().map {
            if(it.category=="motherboard")it.copy(specs=JsonObject(it.specs+mapOf(
                "cpu_families" to JsonArray(listOf(JsonPrimitive("Granite Ridge"))),
                "original" to buildJsonObject { put("Совместимые ядра процессоров AMD","Raphael") }
            ))) else it
        }
        assertTrue(validateBuild(products).errors.any { "семейство" in it })
    }
    @Test fun repeatedFailuresDoNotDuplicateConflictCategories() {
        val products=BuildFixtures.complete()+BuildFixtures.complete().first().copy(active=false)
        val result=validateBuild(products)
        assertEquals(result.errors.distinct(),result.errors)
        assertEquals(result.conflictCategories.distinct(),result.conflictCategories)
        assertTrue("cpu" in result.conflictCategories)
    }
    @Test fun aSataDriveDoesNotRequireM2Dimensions() {
        val products=BuildFixtures.complete().map {
            if(it.category=="storage")it.copy(specs=buildJsonObject { put("interface","SATA") }) else it
        }
        assertTrue(validateBuild(products).compatible)
    }
}
