package techbuild

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class AuthenticationValidationTest {
    @Test fun emailIsTrimmedAndNormalized() { assertEquals("alice+parts@example.com",canonicalEmail("  Alice+Parts@EXAMPLE.COM  ")) }
    @Test fun malformedEmailAddressesAreRejected() {
        for(email in listOf("","name","a@","@example.com","a@example","a@@example.com","a b@example.com","a\nb@example.com")) {
            val error=assertFailsWith<ApiFailure>(email) { canonicalEmail(email) };assertEquals(400,error.code)
        }
    }
    @Test fun emailLengthBoundaryIsEnforced() {
        val valid="a".repeat(242)+"@example.com";assertEquals(254,valid.length);assertEquals(valid,canonicalEmail(valid))
        assertFailsWith<ApiFailure> { canonicalEmail("a"+valid) }
    }
    @Test fun asciiPasswordBoundariesAreEnforced() {
        validPassword("a".repeat(10));validPassword("a".repeat(72))
        for(value in listOf("","a".repeat(9),"a".repeat(73)))assertFailsWith<ApiFailure> { validPassword(value) }
    }
    @Test fun bcryptLimitIsMeasuredInUtf8BytesNotCharacters() {
        validPassword("я".repeat(36))
        val error=assertFailsWith<ApiFailure> { validPassword("я".repeat(37)) };assertEquals(400,error.code)
    }
    @Test fun thirteenthLoginAttemptIsLimitedWithoutBlockingOtherAddresses() {
        val limiter=LoginLimiter();repeat(12) { limiter.check("192.0.2.1") }
        assertEquals(429,assertFailsWith<ApiFailure> { limiter.check("192.0.2.1") }.code)
        repeat(12) { limiter.check("192.0.2.2") }
    }
    @Test fun concurrentLoginAttemptsCannotBypassTheLimit() {
        val limiter=LoginLimiter();val start=CountDownLatch(1);val executor=Executors.newFixedThreadPool(16)
        try {
            val futures=(1..32).map { executor.submit<Boolean> {
                start.await()
                try { limiter.check("192.0.2.3");true } catch(error:ApiFailure) { assertEquals(429,error.code);false }
            } }
            start.countDown();assertEquals(12,futures.count { it.get(10,TimeUnit.SECONDS) })
        } finally { executor.shutdownNow();assertTrue(executor.awaitTermination(10,TimeUnit.SECONDS)) }
    }
}
