package techbuild

import kotlinx.serialization.decodeFromString

/** Explicit coursework prices for the known source records whose price is missing. */
val courseworkPrices:Map<String,Long> by lazy {
    wire.decodeFromString<Map<String,Long>>(
        checkNotNull(object {}.javaClass.getResource("/catalog-prices.json")).readText()
    ).also { prices -> require(prices.values.all { it>0 }) { "Цены дополнения должны быть положительными" } }
}
fun catalogPrice(sourceId:String,sourcePrice:Long):Long =
    if(sourcePrice>0) sourcePrice else courseworkPrices[sourceId] ?: sourcePrice
