package techbuild

import kotlinx.serialization.decodeFromString
import org.jetbrains.exposed.sql.*

/** One-time coursework inventory update. The marker and stock changes commit together. */
fun Store.applyCourseworkCatalog() = tx {
    exec("SELECT pg_advisory_xact_lock(20261202)") { it.next() }
    val applied = exec("SELECT id FROM catalog_updates WHERE id = 'stitch-stock-20261202'") { it.next() } ?: false
    // New source IDs are inserted even after the initial stock update has been applied.
    // Existing prices, stock and archived state are never overwritten.
    val raw = checkNotNull(object {}.javaClass.getResource("/catalog-extras.json")).readText()
    val extras = wire.decodeFromString<List<Product>>(raw)
    extras.forEach { product ->
        if (Products.selectAll().where { Products.sourceId eq product.sourceId }.empty()) writeProduct(product)
    }
    // Upgrade existing databases as well as fresh imports. Do not change stock or assigned prices.
    Products.selectAll().map { it.product() }.forEach { product ->
        val updated=enrichProduct(product)
        if(updated.specs!=product.specs) Products.update({ Products.id eq product.id }) { it[specs]=updated.specs }
    }
    exec("INSERT INTO catalog_updates(id) VALUES ('catalog-specs-20261202-v4') ON CONFLICT DO NOTHING")
    if (!applied) {
        Products.update({ Products.active eq true }) { it[stock] = 10 }
        exec("INSERT INTO catalog_updates(id) VALUES ('stitch-stock-20261202')")
    }
}
