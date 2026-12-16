package techbuild

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.mindrot.jbcrypt.BCrypt
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.*

/** Runs only against a separate, real PostgreSQL database. Never point TEST_DB_URL at the shop DB. */
@Tag("integration")
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class SecurityIntegrationTest {
    private val secret="security-integration-"+"a".repeat(48)
    private val password="Password-for-security-tests-42"
    private fun store()=Store(requireNotNull(System.getenv("TEST_DB_URL")),System.getenv("TEST_DB_USER")?:"techbuild",System.getenv("TEST_DB_PASSWORD")?:"")
    private fun create(store:Store,role:String="customer"):Long=store.tx {
        Users.insert { it[email]="security-${UUID.randomUUID()}@example.invalid";it[name]="Security test";it[Users.password]=BCrypt.hashpw(this@SecurityIntegrationTest.password,BCrypt.gensalt(4));it[Users.role]=role;it[active]=true;it[version]=0 }[Users.id]
    }
    private fun issued(store:Store,id:Long)=store.tx { Sessions(TokenKeys("initial",mapOf("initial" to secret))).issue(Users.selectAll().where { Users.id eq id }.single()) }
    private fun cookie(response:HttpResponse):String=response.headers.getAll(HttpHeaders.SetCookie)!!.first { it.startsWith(REFRESH_COOKIE+"=") }.substringBefore(';')
    private fun rawCookie(value:String)=value.substringAfter('=')

    @Test fun `login audits successes and failures and sets a secure HttpOnly cookie`() {
        store().use { db->
            val id=create(db);val email=db.tx { Users.selectAll().where { Users.id eq id }.single()[Users.email] }
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                suspend fun login(pass:String)=client.post("/api/auth/login") { header("X-TechBuild-CSRF","1");contentType(ContentType.Application.Json);setBody(wire.encodeToString(Credentials(email,pass))) }
                assertEquals(HttpStatusCode.Unauthorized,login("wrong-password").status)
                val success=login(password);assertEquals(HttpStatusCode.OK,success.status)
                val header=success.headers.getAll(HttpHeaders.SetCookie)!!.first()
                assertTrue(header.contains("HttpOnly",true));assertTrue(header.contains("Secure",true));assertTrue(header.contains("SameSite=Strict",true));assertTrue(header.contains("Path=/api/auth",true))
                assertEquals("no-store",success.headers[HttpHeaders.CacheControl])
                assertTrue(db.tx { Audit.selectAll().where { Audit.action eq "auth.login.failed" }.count()>0 })
                assertTrue(db.tx { Audit.selectAll().where { (Audit.actorId eq id) and (Audit.action eq "auth.login.success") }.count()==1L })
            }
        }
    }
    @Test fun `refresh rotation rejects replay and invalidates the newly issued JWT too`() {
        store().use { db->val id=create(db);val initial=issued(db,id)
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                suspend fun refresh(cookie:String)=client.post("/api/auth/refresh") { header("X-TechBuild-CSRF","1");header(HttpHeaders.Cookie,cookie) }
                val oldCookie="$REFRESH_COOKIE=${initial.refresh}"
                val next=refresh(oldCookie);assertEquals(HttpStatusCode.OK,next.status);assertNotEquals(oldCookie,cookie(next))
                val session=wire.decodeFromString<Session>(next.bodyAsText())
                assertEquals(HttpStatusCode.Unauthorized,refresh(oldCookie).status)
                assertEquals(HttpStatusCode.Unauthorized,client.get("/api/me") { bearerAuth(session.token) }.status)
                assertEquals(HttpStatusCode.Unauthorized,refresh(cookie(next)).status)
                assertTrue(db.tx { Audit.selectAll().where { (Audit.actorId eq id) and (Audit.action eq "auth.refresh.replay") }.count()==1L })
            }
        }
    }
    @Test fun `parallel refresh of one token permits one rotation and revokes replayed sessions`() {
        store().use { db->val id=create(db);val initial=issued(db,id);val pool=Executors.newFixedThreadPool(2)
            try {
                val futures=(1..2).map { pool.submit<IssuedSession?> { db.tx { Sessions(TokenKeys("initial",mapOf("initial" to secret))).rotate(initial.refresh) } } }
                val results=futures.map { it.get() };assertEquals(1,results.count { it!=null })
                assertEquals(0L,db.tx { RefreshSessions.selectAll().where { RefreshSessions.userId eq id }.count() })
                assertEquals(1,db.tx { Users.selectAll().where { Users.id eq id }.single()[Users.version] })
            } finally { pool.shutdownNow() }
        }
    }
    @Test fun `logout revokes access and refresh tokens on all devices`() {
        store().use { db->val id=create(db);val a=issued(db,id);val b=issued(db,id)
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                assertEquals(HttpStatusCode.OK,client.post("/api/auth/logout") { header("X-TechBuild-CSRF","1");bearerAuth(a.session.token) }.status)
                assertEquals(HttpStatusCode.Unauthorized,client.get("/api/me") { bearerAuth(b.session.token) }.status)
                assertNull(db.tx { Sessions(TokenKeys("initial",mapOf("initial" to secret))).rotate(b.refresh) })
            }
        }
    }
    @Test fun `cross site and missing CSRF headers cannot refresh or delete`() {
        store().use { db->val id=create(db);val a=issued(db,id)
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                assertEquals(HttpStatusCode.Forbidden,client.post("/api/auth/refresh") { header(HttpHeaders.Cookie,"$REFRESH_COOKIE=${a.refresh}") }.status)
                assertEquals(HttpStatusCode.Forbidden,client.post("/api/auth/refresh") { header("X-TechBuild-CSRF","1");header(HttpHeaders.Origin,"https://evil.example");header(HttpHeaders.Cookie,"$REFRESH_COOKIE=${a.refresh}") }.status)
                assertEquals(HttpStatusCode.Forbidden,client.delete("/api/me") { bearerAuth(a.session.token);contentType(ContentType.Application.Json);setBody(wire.encodeToString(DeleteAccount(password,"УДАЛИТЬ"))) }.status)
                assertEquals(1L,db.tx { Users.selectAll().where { Users.id eq id }.count() })
            }
        }
    }
    @Test fun `password change needs current password and revokes existing sessions`() {
        store().use { db->val id=create(db);val a=issued(db,id);val b=issued(db,id);val email=a.session.user.email
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                suspend fun change(current:String)=client.put("/api/me") { header("X-TechBuild-CSRF","1");bearerAuth(a.session.token);contentType(ContentType.Application.Json);setBody(wire.encodeToString(UserEdit(email,"Changed",password="New-Password-5678",currentPassword=current))) }
                assertEquals(HttpStatusCode.Forbidden,change("wrong").status)
                val changed=change(password);assertEquals(HttpStatusCode.OK,changed.status)
                val fresh=wire.decodeFromString<Session>(changed.bodyAsText())
                assertEquals(HttpStatusCode.Unauthorized,client.get("/api/me") { bearerAuth(b.session.token) }.status)
                assertEquals(HttpStatusCode.OK,client.get("/api/me") { bearerAuth(fresh.token) }.status)
                assertNull(db.tx { Sessions(TokenKeys("initial",mapOf("initial" to secret))).rotate(b.refresh) })
            }
        }
    }
    @Test fun `account deletion erases data and contacts and restores only unshipped reservations`() {
        store().use { db->val id=create(db);val a=issued(db,id)
            val product=db.tx { Products.insert { it[category]="cpu";it[name]="Erasure test";it[brand]="Test";it[description]="";it[price]=10000;it[stock]=5;it[image]="";it[specs]=kotlinx.serialization.json.JsonObject(emptyMap());it[active]=true;it[sourceId]=null }[Products.id] }
            val orders=db.tx {
                PersonalDataConsents.insert { it[userId]=id;it[acceptedAt]="now";it[consentVersion]=CONSENT_VERSION;it[privacyVersion]=PRIVACY_VERSION;it[consentText]="consent";it[privacyText]="privacy" }
                saveBuild(id,BuildInput("Private build",listOf(product)))
                changeCart(id,CartChange(product,2));val pending=checkout(id,Checkout("Secret name","+79000000000","Secret address",note="Secret note",requestId=UUID.randomUUID().toString()))
                changeCart(id,CartChange(product,1));val shipped=checkout(id,Checkout("Secret name","+79000000000","Secret address",requestId=UUID.randomUUID().toString()))
                changeOrder(shipped.id,"processing");changeOrder(shipped.id,"shipped")
                changeCart(id,CartChange(product,1));securityAudit(id,"auth.login.success")
                listOf(pending.id,shipped.id)
            }
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                suspend fun erase(pass:String,confirmation:String)=client.delete("/api/me") { header("X-TechBuild-CSRF","1");bearerAuth(a.session.token);contentType(ContentType.Application.Json);setBody(wire.encodeToString(DeleteAccount(pass,confirmation))) }
                assertEquals(HttpStatusCode.BadRequest,erase(password,"").status)
                assertEquals(HttpStatusCode.Forbidden,erase("wrong","УДАЛИТЬ").status)
                assertEquals(HttpStatusCode.OK,erase(password,"УДАЛИТЬ").status)
                assertEquals(HttpStatusCode.Unauthorized,client.get("/api/me") { bearerAuth(a.session.token) }.status)
            }
            db.tx {
                assertEquals(0L,Users.selectAll().where { Users.id eq id }.count())
                assertEquals(0L,RefreshSessions.selectAll().where { RefreshSessions.userId eq id }.count())
                assertEquals(0L,Cart.selectAll().where { Cart.userId eq id }.count())
                assertEquals(0L,Builds.selectAll().where { Builds.userId eq id }.count())
                assertEquals(0L,PersonalDataConsents.selectAll().where { PersonalDataConsents.userId eq id }.count())
                assertEquals(4,Products.selectAll().where { Products.id eq product }.single()[Products.stock])
                orders.forEach { orderId->val row=Orders.selectAll().where { Orders.id eq orderId }.single();assertNull(row[Orders.userId]);assertEquals("",row[Orders.address]);assertEquals("",row[Orders.phone]);assertEquals("",row[Orders.note]);assertEquals("Аккаунт удалён",row[Orders.recipient]) }
                assertEquals("cancelled",Orders.selectAll().where { Orders.id eq orders[0] }.single()[Orders.status])
                assertEquals("shipped",Orders.selectAll().where { Orders.id eq orders[1] }.single()[Orders.status])
                assertEquals(0L,Audit.selectAll().where { Audit.actorId eq id }.count())
            }
        }
    }
    @Test fun `customer cannot read audit but administrator can`() {
        store().use { db->val customer=issued(db,create(db));val admin=issued(db,create(db,"admin"))
            testApplication {
                application { module(db,secret,TokenKeys("initial",mapOf("initial" to secret)),"https://localhost:8443") }
                assertEquals(HttpStatusCode.Forbidden,client.get("/api/admin/audit") { bearerAuth(customer.session.token) }.status)
                assertEquals(HttpStatusCode.OK,client.get("/api/admin/audit") { bearerAuth(admin.session.token) }.status)
            }
        }
    }
    @Test fun `blocked account cannot refresh even with a valid stored token`() {
        store().use { db->val id=create(db);val a=issued(db,id)
            db.tx { Users.update({Users.id eq id}) { it[active]=false } }
            assertNull(db.tx { Sessions(TokenKeys("initial",mapOf("initial" to secret))).rotate(a.refresh) })
        }
    }
}
