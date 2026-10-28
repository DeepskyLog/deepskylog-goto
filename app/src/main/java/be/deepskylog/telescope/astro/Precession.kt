package be.deepskylog.telescope.astro

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/** A position on the sky: right ascension in degrees (0–360), declination in degrees. */
data class Equatorial(val ra: Double, val dec: Double) {
    /** For people: `RA 18h53m35s, Dec +33°01′45″`. */
    fun text(): String {
        val s = (((ra % 360.0 + 360.0) % 360.0) / 15.0 * 3600).roundToLong() % 86_400
        val d = (abs(dec) * 3600).roundToLong()

        return "RA %02dh%02dm%02ds, Dec %c%02d°%02d′%02d″".format(
            Locale.ROOT, s / 3600, s / 60 % 60, s % 60, if (dec < 0) '-' else '+', d / 3600, d / 60 % 60, d % 60,
        )
    }
}

/** The equinox a position is given in. */
enum class Epoch(val label: String) { J2000("J2000"), DATE("of the date") }

/**
 * Precession between J2000 and the equinox of a date, with the IAU 1976
 * angles (Meeus, Astronomical Algorithms, chapter 21). Nutation and
 * aberration (at most about 20″ together) are left out: far less than the
 * field of an eyepiece and the pointing of a mount.
 */
object Precession {
    private const val J2000 = 2451545.0

    /** The Julian day of a moment in milliseconds since 1970. */
    fun julianDay(epochMillis: Long): Double = epochMillis / 86_400_000.0 + 2440587.5

    fun toDate(position: Equatorial, julianDay: Double): Equatorial =
        rotate(position, matrix(julianDay))

    fun toJ2000(position: Equatorial, julianDay: Double): Equatorial =
        rotate(position, transpose(matrix(julianDay)))

    /** Converts a position from one epoch to the other at the moment. */
    fun convert(position: Equatorial, from: Epoch, to: Epoch, julianDay: Double): Equatorial = when {
        from == to -> position
        to == Epoch.DATE -> toDate(position, julianDay)
        else -> toJ2000(position, julianDay)
    }

    /** The rotation from J2000 to the equinox of the date: Rz(-z) · Ry(θ) · Rz(-ζ). */
    private fun matrix(julianDay: Double): Array<DoubleArray> {
        val t = (julianDay - J2000) / 36525.0
        val arcsec = Math.PI / 180.0 / 3600.0
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) * arcsec
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) * arcsec
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) * arcsec

        val cz = cos(zeta); val sz = sin(zeta)
        val cZ = cos(z); val sZ = sin(z)
        val ct = cos(theta); val st = sin(theta)

        return arrayOf(
            doubleArrayOf(cZ * ct * cz - sZ * sz, -cZ * ct * sz - sZ * cz, -cZ * st),
            doubleArrayOf(sZ * ct * cz + cZ * sz, -sZ * ct * sz + cZ * cz, -sZ * st),
            doubleArrayOf(st * cz, -st * sz, ct),
        )
    }

    private fun transpose(m: Array<DoubleArray>): Array<DoubleArray> =
        Array(3) { i -> DoubleArray(3) { j -> m[j][i] } }

    private fun rotate(position: Equatorial, m: Array<DoubleArray>): Equatorial {
        val ra = Math.toRadians(position.ra)
        val dec = Math.toRadians(position.dec)
        val v = doubleArrayOf(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec))
        val x = m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2]
        val y = m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2]
        val zz = m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]
        val raOut = Math.toDegrees(atan2(y, x)).let { if (it < 0) it + 360.0 else it }

        return Equatorial(raOut, Math.toDegrees(asin(zz.coerceIn(-1.0, 1.0))))
    }
}
