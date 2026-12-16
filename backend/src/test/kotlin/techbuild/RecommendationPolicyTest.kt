package techbuild

import kotlin.test.*

class RecommendationPolicyTest {
    @Test fun exactBudgetSucceedsAndOneKopeckLessDoesNot() {
        val products=BuildFixtures.complete()
        val exact=recommend(products,RecommendationInput(80_000,"gaming"),emptyList())
        assertTrue(assertNotNull(exact.validation).compatible);assertEquals(80_000L,exact.validation!!.total)
        val insufficient=recommend(products,RecommendationInput(79_999,"gaming"),emptyList())
        assertTrue(insufficient.products.isEmpty());assertNull(insufficient.validation)
    }
    @Test fun allSupportedPurposesProduceCompleteVerifiedBuilds() {
        for(purpose in listOf("gaming","work","editing","server")) {
            val result=recommend(BuildFixtures.complete(),RecommendationInput(80_000,purpose),emptyList())
            assertEquals(coreSlots.toSet(),result.products.map { it.category }.toSet())
            assertTrue(assertNotNull(result.validation).compatible)
            assertEquals(8,result.products.map { it.id }.distinct().size)
        }
    }
    @Test fun unknownPurposeAndBothBudgetLimitsAreRejected() {
        for(input in listOf(RecommendationInput(80_000,"unknown"),RecommendationInput(99,"work"),RecommendationInput(10_000_000_001,"gaming"))) {
            val error=assertFailsWith<ApiFailure> { recommend(BuildFixtures.complete(),input,emptyList()) }
            assertEquals(400,error.code)
        }
    }
    @Test fun archivedOutOfStockAndUnpricedPartsAreExcluded() {
        val base=BuildFixtures.complete()
        for(unavailable in listOf(base[4].copy(active=false),base[4].copy(stock=0),base[4].copy(price=0))) {
            val result=recommend(base.filter { it.category!="psu" }+unavailable,RecommendationInput(100_000,"work"),emptyList())
            assertTrue(result.products.isEmpty());assertNull(result.validation);assertTrue("Блок питания" in result.message)
        }
    }
    @Test fun aMoreExpensiveIncompatibleGpuIsNeverRecommended() {
        val base=BuildFixtures.complete()
        val oversized=BuildFixtures.withSpecs(base.first { it.category=="gpu" },"length_mm" to 500).copy(id=90,price=20_000)
        val result=recommend(base+oversized,RecommendationInput(100_000,"gaming"),emptyList())
        assertTrue(assertNotNull(result.validation).compatible);assertFalse(result.products.any { it.id==90L })
    }
    @Test fun completeButUnverifiedConfigurationIsNotAdvertisedAsReady() {
        val incomplete=BuildFixtures.complete().map { if(it.category=="gpu")it.copy(specs=it.specs.let { specs->kotlinx.serialization.json.JsonObject(specs-"power_w") }) else it }
        val result=recommend(incomplete,RecommendationInput(100_000,"gaming"),emptyList())
        assertTrue(result.products.isEmpty());assertNull(result.validation)
    }
    @Test fun additionalCompatibilityRulesAreAppliedToRecommendations() {
        val rule=Rule(name="No matching chipset",leftCategory="cpu",leftKey="socket",rightCategory="ram",rightKey="memory_type")
        val result=recommend(BuildFixtures.complete(),RecommendationInput(100_000,"gaming"),listOf(rule))
        assertTrue(result.products.isEmpty())
    }
    @Test fun purposeChangesBudgetAllocationWithoutInventingPerformance() {
        val base=BuildFixtures.complete()
        val betterCpu=base.first { it.category=="cpu" }.copy(id=101,price=20_000)
        val betterGpu=base.first { it.category=="gpu" }.copy(id=102,price=20_000)
        val catalog=base+betterCpu+betterGpu
        val gaming=recommend(catalog,RecommendationInput(90_000,"gaming"),emptyList())
        val editing=recommend(catalog,RecommendationInput(90_000,"editing"),emptyList())
        assertTrue(gaming.products.any { it.id==102L });assertFalse(gaming.products.any { it.id==101L })
        assertTrue(editing.products.any { it.id==101L });assertFalse(editing.products.any { it.id==102L })
        assertEquals(90_000L,assertNotNull(gaming.validation).total);assertEquals(90_000L,assertNotNull(editing.validation).total)
    }
    @Test fun recommendationDoesNotMutateTheInputCatalog() {
        val catalog=BuildFixtures.complete();val before=wire.encodeToString(kotlinx.serialization.builtins.ListSerializer(Product.serializer()),catalog)
        recommend(catalog,RecommendationInput(100_000,"gaming"),emptyList())
        assertEquals(before,wire.encodeToString(kotlinx.serialization.builtins.ListSerializer(Product.serializer()),catalog))
    }
}
