package techbuild

import kotlinx.serialization.json.*
import kotlin.test.*

class CatalogPricesTest {
    @Test fun everyKnownMissingPriceHasAnExplicitReplacement() {
        val raw=wire.parseToJsonElement(java.io.File("../catalog/source.json").readText()).jsonArray
        val missing=raw.map { it.jsonObject }.filter {
            !it["id"]!!.jsonPrimitive.contentOrNull.isNullOrBlank() &&
            (it["price_original"]?.jsonPrimitive?.doubleOrNull?:0.0)<=0 &&
            (it["price_discounted"]?.jsonPrimitive?.doubleOrNull?:0.0)<=0
        }.map { it.getValue("id").jsonPrimitive.content }.toSet()
        assertEquals(64,missing.size)
        assertEquals(missing,courseworkPrices.keys)
        assertTrue(importedProducts(raw).first.all { it.price>0 })
    }
    @Test fun anAssignedSourcePriceTakesPrecedence() {
        assertEquals(123456L,catalogPrice("5054485",123456L))
    }
    @Test fun unrelatedProductsDoNotReceiveGuessedPrices() {
        assertEquals(0L,catalogPrice("unknown-source-id",0))
    }
}
