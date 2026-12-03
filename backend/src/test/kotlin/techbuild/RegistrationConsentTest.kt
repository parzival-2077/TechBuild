package techbuild

import kotlin.test.*

class RegistrationConsentTest {
    private val valid=Credentials("user@example.invalid","test-password","User",true,CONSENT_VERSION,PRIVACY_VERSION)
    @Test fun registrationRequiresAnExplicitConsent() {
        val error=assertFailsWith<ApiFailure> { requireRegistrationConsent(valid.copy(personalDataConsent=false)) }
        assertEquals(400,error.code)
    }
    @Test fun staleDocumentsAreRejected() {
        assertFailsWith<ApiFailure> { requireRegistrationConsent(valid.copy(consentVersion="old")) }
        assertFailsWith<ApiFailure> { requireRegistrationConsent(valid.copy(privacyVersion="old")) }
    }
    @Test fun currentExplicitConsentIsAccepted() { requireRegistrationConsent(valid) }
    @Test fun oldClientsDoNotImplyConsent() {
        val input=wire.decodeFromString<Credentials>("""{"email":"user@example.invalid","password":"test-password","name":"User"}""")
        assertFalse(input.personalDataConsent)
        assertFailsWith<ApiFailure> { requireRegistrationConsent(input) }
    }
    @Test fun documentsIdentifyTheProvidedOperatorAndRemainSeparate() {
        assertTrue(PERSONAL_DATA_OPERATOR in privacyPolicyText)
        assertTrue(PERSONAL_DATA_CONTACT in personalDataConsentText)
        assertNotEquals(privacyPolicyText,personalDataConsentText)
    }
}
