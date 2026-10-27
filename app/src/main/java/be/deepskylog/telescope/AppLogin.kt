package be.deepskylog.telescope

import android.net.Uri
import androidx.core.net.toUri
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Logging in with Google or GitHub. The providers refuse to log in inside a
 * web view, so the login runs in the browser (a Custom Tab) on DeepskyLog's
 * /app/login (AppLoginController), which hands a one-time code back through
 * dslgoto://login?code=…. The app redeems it in its web view with the secret
 * whose SHA-256 it sent (as PKCE, RFC 7636), so another app that catches the
 * link cannot use the code.
 */
object AppLogin {
    private val PROVIDER_PATH = Regex("^/oauth/(google|github)/?$")

    /** The provider of a link to DeepskyLog's /oauth/{provider}, or null. */
    fun providerOf(uri: Uri, site: Uri): String? {
        if (uri.host != site.host) return null
        return PROVIDER_PATH.find(uri.path ?: "")?.groupValues?.get(1)
    }

    fun newVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return base64Url(bytes)
    }

    /** The SHA-256 of the verifier, base64url without padding (43 characters). */
    fun challengeOf(verifier: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun startUrl(site: String, provider: String, verifier: String): String =
        "$site/app/login".toUri().buildUpon()
            .appendQueryParameter("provider", provider)
            .appendQueryParameter("challenge", challengeOf(verifier))
            .build().toString()

    fun redeemUrl(site: String, code: String, verifier: String): String =
        "$site/app/login/redeem".toUri().buildUpon()
            .appendQueryParameter("code", code)
            .appendQueryParameter("verifier", verifier)
            .build().toString()

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
