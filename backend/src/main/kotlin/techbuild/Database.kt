package techbuild

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.serialization.json.JsonObject
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.json.jsonb
import org.jetbrains.exposed.sql.transactions.transaction

object Users : Table("users") {
    val id = long("id").autoIncrement(); val email = varchar("email",254); val name = varchar("name",120)
    val password = varchar("password_hash",100); val role = varchar("role",20); val active = bool("active"); val version = integer("token_version")
    override val primaryKey = PrimaryKey(id)
}
object PersonalDataConsents : Table("personal_data_consents") {
    val userId=long("user_id");val acceptedAt=varchar("accepted_at",40)
    val consentVersion=varchar("consent_version",40);val privacyVersion=varchar("privacy_version",40)
    val consentText=text("consent_text");val privacyText=text("privacy_text")
}
object RefreshSessions : Table("refresh_sessions") {
    val tokenHash=varchar("token_hash",64); val userId=long("user_id"); val family=varchar("family",36)
    val version=integer("token_version"); val expiresAt=long("expires_at"); val used=bool("used")
    override val primaryKey=PrimaryKey(tokenHash)
}
object Categories : Table("categories") { val id = varchar("id",40); val name = varchar("name",100); override val primaryKey = PrimaryKey(id) }
object Products : Table("products") {
    val id = long("id").autoIncrement(); val category = varchar("category",40); val name = varchar("name",300); val brand = varchar("brand",120)
    val description = text("description"); val price = long("price"); val stock = integer("stock"); val image = text("image")
    val specs = jsonb<JsonObject>("specs", wire); val active = bool("active"); val sourceId = varchar("source_id",100).nullable()
    override val primaryKey = PrimaryKey(id)
}
object Builds : Table("builds") { val id=long("id").autoIncrement(); val userId=long("user_id"); val name=varchar("name",160); override val primaryKey=PrimaryKey(id) }
object BuildItems : Table("build_items") { val buildId=long("build_id"); val productId=long("product_id"); override val primaryKey=PrimaryKey(buildId,productId) }
object Cart : Table("cart_items") { val userId=long("user_id"); val productId=long("product_id"); val quantity=integer("quantity"); override val primaryKey=PrimaryKey(userId,productId) }
object Orders : Table("orders") {
    val id=long("id").autoIncrement(); val userId=long("user_id").nullable(); val status=varchar("status",20); val total=long("total")
    val recipient=varchar("recipient",120); val phone=varchar("phone",30); val address=varchar("address",500); val note=varchar("note",1000)
    val createdAt=varchar("created_at",40); val requestId=varchar("request_id",80); override val primaryKey=PrimaryKey(id)
}
object OrderItems : Table("order_items") { val id=long("id").autoIncrement(); val orderId=long("order_id"); val productId=long("product_id"); val name=varchar("name",300); val price=long("price"); val quantity=integer("quantity"); override val primaryKey=PrimaryKey(id) }
object Templates : Table("templates") { val id=long("id").autoIncrement(); val name=varchar("name",160); val purpose=varchar("purpose",40); val description=varchar("description",2000); val published=bool("published"); override val primaryKey=PrimaryKey(id) }
object TemplateItems : Table("template_items") { val templateId=long("template_id"); val productId=long("product_id"); override val primaryKey=PrimaryKey(templateId,productId) }
object Rules : Table("compatibility_rules") {
    val id=long("id").autoIncrement(); val name=varchar("name",200); val leftCategory=varchar("left_category",40); val leftKey=varchar("left_key",100)
    val rightCategory=varchar("right_category",40); val rightKey=varchar("right_key",100); val operator=varchar("operator",20); val enabled=bool("enabled"); override val primaryKey=PrimaryKey(id)
}
object Audit : Table("audit_log") { val id=long("id").autoIncrement(); val actorId=long("actor_id").nullable(); val action=varchar("action",100); val target=varchar("target",100); val createdAt=varchar("created_at",40) }
class Store(url: String, username: String, password: String) : AutoCloseable {
    val pool = HikariDataSource(HikariConfig().apply { jdbcUrl=url; this.username=username; this.password=password; maximumPoolSize=16; minimumIdle=2; connectionTimeout=5000; transactionIsolation="TRANSACTION_READ_COMMITTED" })
    val db: Database
    init { Flyway.configure().dataSource(pool).load().migrate(); db=Database.connect(pool) }
    fun <T> tx(block: Transaction.()->T): T = transaction(db) { block() }
    override fun close() { pool.close() }
}
fun ResultRow.product() = Product(this[Products.id],this[Products.category],this[Products.name],this[Products.brand],this[Products.description],this[Products.price],this[Products.stock],this[Products.image],this[Products.specs],this[Products.active],this[Products.sourceId])
fun ResultRow.user() = User(this[Users.id],this[Users.email],this[Users.name],this[Users.role],this[Users.active])
fun ResultRow.rule() = Rule(this[Rules.id],this[Rules.name],this[Rules.leftCategory],this[Rules.leftKey],this[Rules.rightCategory],this[Rules.rightKey],this[Rules.operator],this[Rules.enabled])
