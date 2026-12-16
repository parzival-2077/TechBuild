package techbuild

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

const val APP_VERSION = "2026.12.17.1"

val wire = Json { ignoreUnknownKeys = true; encodeDefaults = true }
@Serializable data class ErrorMessage(val message: String)
@Serializable data class Category(val id: String, val name: String)
@Serializable data class Product(val id: Long = 0, val category: String, val name: String, val brand: String = "", val description: String = "", val price: Long, val stock: Int = 0, val image: String = "", val specs: JsonObject = JsonObject(emptyMap()), val active: Boolean = true, val sourceId: String? = null)
@Serializable data class ProductPage(val items: List<Product>, val total: Long, val page: Int, val pages: Int)
@Serializable data class Credentials(val email: String, val password: String, val name: String = "", val personalDataConsent:Boolean=false, val consentVersion:String="", val privacyVersion:String="")
@Serializable data class User(val id: Long, val email: String, val name: String, val role: String = "customer", val active: Boolean = true)
@Serializable data class UserEdit(val email: String, val name: String, val role: String = "customer", val active: Boolean = true, val password: String = "", val currentPassword: String = "")
@Serializable data class Session(val token: String, val user: User)
@Serializable data class DeleteAccount(val password:String, val confirmation:String)
@Serializable data class AuditEvent(val id:Long, val actorId:Long?, val action:String, val target:String, val createdAt:String)
@Serializable data class BuildInput(val name: String, val productIds: List<Long>)
@Serializable data class Build(val id: Long, val name: String, val products: List<Product>, val validation: Validation)
@Serializable data class CheckInput(val productIds: List<Long>)
@Serializable data class Validation(val errors: List<String>, val warnings: List<String>, val total: Long, val watts: Int? = null, val recommendedWatts: Int? = null, val complete: Boolean = false, val conflictCategories: List<String> = emptyList()) { val compatible: Boolean get() = errors.isEmpty() && warnings.isEmpty() && complete }
@Serializable data class CartChange(val productId: Long, val quantity: Int)
@Serializable data class CartItem(val product: Product, val quantity: Int)
@Serializable data class Checkout(val recipient: String, val phone: String, val address: String, val note: String = "", val requestId: String)
@Serializable data class OrderItem(val productId: Long, val name: String, val price: Long, val quantity: Int)
@Serializable data class Order(val id: Long, val userId: Long, val status: String, val total: Long, val recipient: String, val phone: String, val address: String, val note: String, val createdAt: String, val items: List<OrderItem>)
@Serializable data class StatusChange(val status: String)
@Serializable data class TemplateInput(val name: String, val purpose: String, val description: String, val productIds: List<Long>, val published: Boolean)
@Serializable data class Template(val id: Long, val name: String, val purpose: String, val description: String, val published: Boolean, val products: List<Product>, val validation: Validation)
@Serializable data class Rule(val id: Long = 0, val name: String, val leftCategory: String, val leftKey: String, val rightCategory: String, val rightKey: String, val operator: String = "equal", val enabled: Boolean = true)
@Serializable data class ImportResult(val inserted: Int, val updated: Int, val warnings: List<String>)
@Serializable data class Health(val status: String, val version:String=APP_VERSION)
val coreSlots = listOf("cpu", "motherboard", "ram", "gpu", "psu", "case", "storage", "cooler")
val slotNames = mapOf("cpu" to "Процессор", "motherboard" to "Материнская плата", "ram" to "Оперативная память", "gpu" to "Видеокарта", "psu" to "Блок питания", "case" to "Корпус", "storage" to "Накопитель", "cooler" to "Охлаждение")
fun money(kopeks: Long): String = "${kopeks / 100},${(kopeks % 100).toString().padStart(2, '0')} ₽"
@Serializable data class RecommendationInput(val budget: Long, val purpose: String)
@Serializable data class RecommendationResult(val products: List<Product>, val validation: Validation?, val message: String)

@Serializable data class ComponentQuery(
    val category:String, val selectedIds:List<Long> = emptyList(), val search:String = "",
    val page:Int = 1, val size:Int = 12, val inStock:Boolean = false,
    val compatibleOnly:Boolean = true, val includeUnknown:Boolean = false
)
@Serializable data class ComponentOption(val product:Product,val errors:List<String>,val warnings:List<String>)
@Serializable data class ComponentPage(
    val items:List<ComponentOption>,val total:Int,val page:Int,val pages:Int,
    val hiddenConflicts:Int = 0,val hiddenUnknown:Int = 0
)
