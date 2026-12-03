package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class CatalogImportTest {
    private val raw=wire.parseToJsonElement("""[{"id":"one","name":"CPU","price_original":1234.56,"price_discounted":0,"brand_name":"AMD","categories":[{"name":"Процессоры"}],"characteristics":{"General":[{"title":"Сокет","value":"AM5"},{"title":"Тепловыделение (TDP)","value":"120 Вт"}]}}]""").jsonArray
    @Test fun priceAndStock() { val (ps,_)=importedProducts(raw);assertEquals(123456,ps.single().price);assertEquals(0,ps.single().stock);assertEquals("cpu",ps.single().category) }
    @Test fun normalizedAndOriginal() { val p=importedProducts(raw).first.single();assertEquals("AM5",p.s("socket"));assertEquals(120,p.n("power_w"));assertTrue("original" in p.specs) }
    @Test fun incompleteSkippedWithWarning() { val (ps,warnings)=importedProducts(JsonArray(raw+buildJsonObject { put("id",JsonNull);put("name",JsonNull) }));assertEquals(1,ps.size);assertTrue(warnings.any { "Пропущена" in it }) }
    @Test fun duplicateIdRejected() { assertFailsWith<IllegalArgumentException> { importedProducts(JsonArray(raw+raw)) } }
    @Test fun negativePriceRejected() { val bad=JsonArray(listOf(JsonObject(raw.first().jsonObject+mapOf("price_original" to JsonPrimitive(-1)))));assertFailsWith<IllegalArgumentException> { importedProducts(bad) } }
    @Test fun discountIsUsed() { val d=JsonArray(listOf(JsonObject(raw.first().jsonObject+mapOf("price_discounted" to JsonPrimitive(1000)))));assertEquals(100000,importedProducts(d).first.single().price) }
    @Test fun emptyCatalogRecommendation() { val r=recommend(emptyList(),RecommendationInput(100000,"gaming"),emptyList());assertTrue(r.products.isEmpty());assertTrue(r.message.contains("Нет доступных")) }
    @Test fun invalidBudgetRejected() { assertFailsWith<ApiFailure> { recommend(emptyList(),RecommendationInput(-1,"work"),emptyList()) } }
    @Test fun realCatalog() {
        val file=java.io.File("../catalog/source.json")
        val raw=wire.parseToJsonElement(file.readText()).jsonArray
        val (products,warnings)=importedProducts(raw)
        assertEquals(251,raw.size);assertEquals(250,products.size)
        assertEquals(0,products.sumOf { it.stock });assertTrue(products.all { it.price>0 })
        assertTrue(warnings.any { "Пропущена" in it })
    }
}
