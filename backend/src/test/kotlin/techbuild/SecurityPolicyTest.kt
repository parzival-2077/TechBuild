package techbuild

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.Date
import kotlin.test.*

class SecurityPolicyTest {
    private val secret="a".repeat(48)
    private val origin="https://localhost:8443"
    @Test fun `access token expires in fifteen minutes`() {
        val keys=TokenKeys("v1",mapOf("v1" to secret));val token=keys.verify(keys.issue(7,3))
        assertEquals(900L,token.expiresAt.time/1000-token.issuedAt.time/1000)
        assertEquals("7",token.subject);assertEquals(3,token.getClaim("v").asInt());assertEquals("v1",token.keyId)
    }
    @Test fun `new key verifies previous access tokens during rotation`() {
        val old=TokenKeys("old",mapOf("old" to secret));val new=TokenKeys("new",mapOf("old" to secret,"new" to "b".repeat(48)))
        assertEquals("4",new.verify(old.issue(4,0)).subject)
        assertEquals("new",new.verify(new.issue(4,0)).keyId)
    }
    @Test fun `removing old key revokes its access tokens`() {
        val token=TokenKeys("old",mapOf("old" to secret)).issue(4,0)
        assertFails { TokenKeys("new",mapOf("new" to "b".repeat(48))).verify(token) }
    }
    @Test fun `unknown key cannot select a fallback secret`() {
        val token=JWT.create().withKeyId("unknown").withIssuer("techbuild").withAudience("techbuild-web").sign(Algorithm.HMAC256(secret))
        assertFails { TokenKeys("v1",mapOf("v1" to secret)).verify(token) }
    }
    @Test fun `old release tokens without key id have a controlled upgrade path`() {
        val token=JWT.create().withIssuer("techbuild").withAudience("techbuild-web").withSubject("1").withExpiresAt(Date.from(Instant.now().plusSeconds(60))).sign(Algorithm.HMAC256(secret))
        assertEquals("1",TokenKeys("v1",mapOf("v1" to secret)).verify(token).subject)
    }
    @Test fun `wrong signature is rejected`() { assertFails { TokenKeys("v1",mapOf("v1" to "b".repeat(48))).verify(TokenKeys("v1",mapOf("v1" to secret)).issue(1,0)) } }
    @Test fun `expired JWT is rejected`() { assertFails { val keys=TokenKeys("v1",mapOf("v1" to secret)) { Instant.now().minusSeconds(901) };keys.verify(keys.issue(1,0)) } }
    @Test fun `wrong audience is rejected`() {
        val token=JWT.create().withKeyId("v1").withIssuer("techbuild").withAudience("other").sign(Algorithm.HMAC256(secret))
        assertFails { TokenKeys("v1",mapOf("v1" to secret)).verify(token) }
    }
    @Test fun `wrong issuer is rejected`() {
        val token=JWT.create().withKeyId("v1").withIssuer("other").withAudience("techbuild-web").sign(Algorithm.HMAC256(secret))
        assertFails { TokenKeys("v1",mapOf("v1" to secret)).verify(token) }
    }
    @Test fun `unsigned JWT is rejected`() {
        val token=JWT.create().withKeyId("v1").withIssuer("techbuild").withAudience("techbuild-web").sign(Algorithm.none())
        assertFails { TokenKeys("v1",mapOf("v1" to secret)).verify(token) }
    }
    @Test fun `short secret is rejected`() { assertFailsWith<IllegalArgumentException> { TokenKeys("v1",mapOf("v1" to "short")) } }
    @Test fun `missing active key is rejected`() { assertFailsWith<IllegalArgumentException> { TokenKeys("missing",mapOf("v1" to secret)) } }
    @Test fun `unsafe key id is rejected`() { assertFailsWith<IllegalArgumentException> { TokenKeys("../key",mapOf("../key" to secret)) } }
    @Test fun `same origin with explicit header is accepted`() { requireCsrf("1",origin,origin,"same-origin") }
    @Test fun `API client with explicit header is accepted`() { requireCsrf("1",null,origin,null) }
    @Test fun `missing CSRF header is rejected`() { assertEquals(403,assertFailsWith<ApiFailure> { requireCsrf(null,origin,origin,"same-origin") }.code) }
    @Test fun `forged header value is rejected`() { assertFailsWith<ApiFailure> { requireCsrf("true",origin,origin,"same-origin") } }
    @Test fun `cross origin is rejected`() { assertFailsWith<ApiFailure> { requireCsrf("1","https://evil.example",origin,"cross-site") } }
    @Test fun `same site different port is rejected`() { assertFailsWith<ApiFailure> { requireCsrf("1","https://localhost:9443",origin,"same-site") } }
    @Test fun `null origin is rejected`() { assertFailsWith<ApiFailure> { requireCsrf("1","null",origin,null) } }
    @Test fun `cross site metadata without origin is rejected`() { assertFailsWith<ApiFailure> { requireCsrf("1",null,origin,"cross-site") } }
    @Test fun `refresh secrets use independent random bytes`() {
        val tokens=(1..128).map { randomRefreshToken() };assertEquals(128,tokens.toSet().size)
        assertTrue(tokens.all { it.matches(Regex("[A-Za-z0-9_-]{43}")) })
    }
    @Test fun `refresh database stores only SHA256 fingerprints`() {
        val raw=randomRefreshToken();val hash=refreshHash(raw)
        assertEquals(64,hash.length);assertEquals(hash,refreshHash(raw));assertNotEquals(raw,hash);assertNotEquals(hash,refreshHash(randomRefreshToken()))
    }
    @Test fun `full refresh lifetime is thirty days`() { assertEquals(2592000L,REFRESH_SECONDS) }
    @Test fun `account deletion needs exact confirmation`() { requireDeletion(DeleteAccount("password","УДАЛИТЬ")) }
    @Test fun `empty confirmation rejects deletion`() { assertFailsWith<ApiFailure> { requireDeletion(DeleteAccount("password","")) } }
    @Test fun `approximate confirmation rejects deletion`() { assertFailsWith<ApiFailure> { requireDeletion(DeleteAccount("password","удалить")) } }
}
