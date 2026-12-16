package techbuild

import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.DecodedJWT
import com.auth0.jwt.interfaces.JWTVerifier
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.lessEq
import org.mindrot.jbcrypt.BCrypt
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.UUID

const val ACCESS_SECONDS=900L
const val REFRESH_SECONDS=30L*24*60*60
const val REFRESH_COOKIE="__Secure-techbuild_refresh"

/** Library JWT verifiers; key ids never select an algorithm supplied by the client. */
class TokenKeys(val currentId:String, private val keys:Map<String,String>, private val now:()->Instant={Instant.now()}) {
    init {
        require(currentId.matches(Regex("[A-Za-z0-9_-]{1,60}")) && currentId in keys)
        require(keys.size in 1..5 && keys.values.all { it.length>=32 }) { "JWT keys must contain at least 32 characters" }
    }
    private val verifiers=keys.mapValues { (_,secret)->JWT.require(Algorithm.HMAC256(secret)).withIssuer("techbuild").withAudience("techbuild-web").build() }
    fun issue(user:Long,version:Int):String=JWT.create().withKeyId(currentId).withIssuer("techbuild").withAudience("techbuild-web")
        .withJWTId(UUID.randomUUID().toString()).withSubject(user.toString()).withClaim("v",version).withIssuedAt(Date.from(now()))
        .withExpiresAt(Date.from(now().plusSeconds(ACCESS_SECONDS))).sign(Algorithm.HMAC256(keys.getValue(currentId)))
    fun verify(token:String):DecodedJWT {
        val kid=JWT.decode(token).keyId
        if(kid!=null) return (verifiers[kid]?:throw JWTVerificationException("Unknown JWT key")).verify(token)
        // Upgrade path for the previous release, which issued JWTs without kid.
        for(verifier in verifiers.values) runCatching { verifier.verify(token) }.getOrNull()?.let { return it }
        throw JWTVerificationException("Invalid JWT")
    }
    val verifier:JWTVerifier=object:JWTVerifier {
        override fun verify(token:String):DecodedJWT=this@TokenKeys.verify(token)
        override fun verify(jwt:DecodedJWT):DecodedJWT=verify(jwt.token)
    }
    companion object {
        fun environment(secret:String):TokenKeys {
            val previous=System.getenv("JWT_PREVIOUS_KEYS")?.takeIf { it.isNotBlank() }?.let { wire.parseToJsonElement(it).jsonObject.mapValues { e->e.value.jsonPrimitive.content } }?:emptyMap()
            val id=System.getenv("JWT_KEY_ID")?.takeIf { it.isNotBlank() }?:"initial"
            require(id !in previous) { "Current JWT key id duplicates a previous key" }
            return TokenKeys(id,previous+(id to secret))
        }
    }
}
fun randomRefreshToken():String=ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
fun refreshHash(token:String):String=MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
fun requireCsrf(header:String?,origin:String?,expectedOrigin:String,fetchSite:String?) {
    need(header=="1" && (origin==null || origin==expectedOrigin) && fetchSite !in listOf("cross-site"),403,"Запрос с чужого сайта запрещён")
}
fun ApplicationCall.checkCsrf(origin:String)=requireCsrf(request.headers["X-TechBuild-CSRF"],request.headers[HttpHeaders.Origin],origin,request.headers["Sec-Fetch-Site"])
fun ApplicationCall.refreshCookie(token:String,expires:Long=REFRESH_SECONDS) {
    response.cookies.append(Cookie(REFRESH_COOKIE,token,path="/api/auth",maxAge=expires.toInt(),secure=true,httpOnly=true,extensions=mapOf("SameSite" to "Strict")))
}
fun securityAudit(actor:Long?,action:String,target:String="auth") {
    Audit.insert { it[actorId]=actor; it[Audit.action]=action; it[Audit.target]=target; it[createdAt]=Instant.now().toString() }
}
data class IssuedSession(val session:Session,val refresh:String,val remaining:Long)
class Sessions(private val keys:TokenKeys,private val now:()->Long={Instant.now().epochSecond}) {
    fun issue(row:ResultRow,family:String=UUID.randomUUID().toString(),expiry:Long=now()+REFRESH_SECONDS):IssuedSession {
        RefreshSessions.deleteWhere { expiresAt lessEq now() }
        val raw=randomRefreshToken()
        RefreshSessions.insert {
            it[tokenHash]=refreshHash(raw);it[userId]=row[Users.id];it[RefreshSessions.family]=family
            it[version]=row[Users.version];it[expiresAt]=expiry;it[used]=false
        }
        return IssuedSession(Session(keys.issue(row[Users.id],row[Users.version]),row.user()),raw,expiry-now())
    }
    /** Must be called inside a transaction. A denied replay is returned so revocation commits. */
    fun rotate(raw:String):IssuedSession? {
        if(!raw.matches(Regex("[A-Za-z0-9_-]{43}"))) return null
        val hash=refreshHash(raw)
        val candidate=RefreshSessions.selectAll().where { RefreshSessions.tokenHash eq hash }.singleOrNull()?:return null
        val user=Users.selectAll().where { Users.id eq candidate[RefreshSessions.userId] }.forUpdate().singleOrNull()?:return null
        val row=RefreshSessions.selectAll().where { RefreshSessions.tokenHash eq hash }.forUpdate().singleOrNull()?:return null
        if(row[RefreshSessions.used]) {
            revoke(user[Users.id]);securityAudit(user[Users.id],"auth.refresh.replay");return null
        }
        if(!user[Users.active] || row[RefreshSessions.version]!=user[Users.version] || row[RefreshSessions.expiresAt]<=now()) return null
        RefreshSessions.update({RefreshSessions.tokenHash eq hash}) { it[used]=true }
        return issue(user,row[RefreshSessions.family],row[RefreshSessions.expiresAt])
    }
    fun revoke(user:Long) {
        Users.update({Users.id eq user}) { with(SqlExpressionBuilder) { it[version]=version+1 } }
        RefreshSessions.deleteWhere { userId eq user }
    }
}
fun requireDeletion(input:DeleteAccount) { need(input.confirmation=="УДАЛИТЬ",message="Введите УДАЛИТЬ для подтверждения") }
/** One transaction: cancel unshipped reservations, erase contacts, detach impersonal sales. */
fun eraseAccount(user:Long,input:DeleteAccount) {
    requireDeletion(input)
    val row=Users.selectAll().where { Users.id eq user }.forUpdate().singleOrNull()?:throw ApiFailure(401,"Войдите в аккаунт")
    need(input.password.toByteArray().size<=72 && BCrypt.checkpw(input.password,row[Users.password]),403,"Неверный пароль")
    need(row[Users.role]!="admin",409,"Перед удалением администратор должен передать права через другого администратора")
    val orders=Orders.selectAll().where { Orders.userId eq user }.orderBy(Orders.id).forUpdate().toList()
    orders.filter { it[Orders.status] in listOf("new","processing") }.forEach { changeOrder(it[Orders.id],"cancelled",user) }
    Orders.update({Orders.userId eq user}) {
        it[userId]=null;it[recipient]="Аккаунт удалён";it[phone]="";it[address]="";it[note]="";it[requestId]=UUID.randomUUID().toString()
    }
    Builds.deleteWhere { userId eq user }
    Cart.deleteWhere { userId eq user }
    PersonalDataConsents.deleteWhere { userId eq user }
    // Remove identifiers from historical events; never store email, password, JWT or refresh token.
    Audit.update({Audit.actorId eq user}) { it[actorId]=null;it[target]="erased" }
    Audit.update({(Audit.target eq user.toString()) and (Audit.action like "user.%")}) { it[target]="erased" }
    Users.deleteWhere { id eq user } // refresh sessions cascade; audit/order references are detached.
    securityAudit(null,"account.deleted","erased")
}
