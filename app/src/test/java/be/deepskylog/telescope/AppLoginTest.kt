package be.deepskylog.telescope

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppLoginTest {
    @Test
    fun givesTheChallengeOfRfc7636() {
        // RFC 7636, appendix B; AppLoginController::challengeOf() gives the same
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", AppLogin.challengeOf("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun makesANewSecretForEveryLogin() {
        val verifier = AppLogin.newVerifier()
        assertEquals(43, verifier.length)
        assertNotEquals(verifier, AppLogin.newVerifier())
    }
}
