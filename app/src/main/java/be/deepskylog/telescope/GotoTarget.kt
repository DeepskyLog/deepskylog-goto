package be.deepskylog.telescope

import android.net.Uri
import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Equatorial

/**
 * The object a DeepskyLog page asks the mount to go to. The At the eyepiece
 * page links to
 *
 *     dslgoto://goto?name=M%2031&ra=10.68458&dec=41.26875&epoch=J2000
 *
 * with the right ascension and declination in degrees: J2000 for deep-sky
 * objects, `epoch=date` for planets, comets and the Moon, which DeepskyLog
 * calculates for the moment of the list.
 */
data class GotoTarget(val name: String, val position: Equatorial, val epoch: Epoch) {
    companion object {
        const val SCHEME = "dslgoto"

        fun fromUri(uri: Uri?): GotoTarget? {
            if (uri == null || uri.scheme != SCHEME) return null

            return fromParameters(
                uri.getQueryParameter("name"),
                uri.getQueryParameter("ra"),
                uri.getQueryParameter("dec"),
                uri.getQueryParameter("epoch"),
            )
        }

        /** Null when the position is missing or impossible. */
        fun fromParameters(name: String?, ra: String?, dec: String?, epoch: String?): GotoTarget? {
            val raValue = ra?.toDoubleOrNull() ?: return null
            val decValue = dec?.toDoubleOrNull() ?: return null
            if (raValue !in 0.0..360.0 || decValue !in -90.0..90.0) return null

            return GotoTarget(
                name?.takeIf { it.isNotBlank() } ?: "?",
                Equatorial(raValue % 360.0, decValue),
                if (epoch.equals("date", ignoreCase = true)) Epoch.DATE else Epoch.J2000,
            )
        }
    }
}
