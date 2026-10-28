package be.deepskylog.telescope.astro

import org.junit.Assert.assertEquals
import org.junit.Test

class PrecessionTest {
    // Meeus, Astronomical Algorithms, example 21.b: θ Persei to 2028 November 13.19 TD
    private val thetaPersei = Equatorial(41.054063, 49.227750)
    private val jd = 2462088.69

    @Test
    fun precessesJ2000ToTheDate() {
        val position = Precession.toDate(thetaPersei, jd)
        assertEquals(41.547214, position.ra, 1e-4)
        assertEquals(49.348483, position.dec, 1e-4)
    }

    @Test
    fun precessesBackToJ2000() {
        val position = Precession.toJ2000(Precession.toDate(thetaPersei, jd), jd)
        assertEquals(thetaPersei.ra, position.ra, 1e-9)
        assertEquals(thetaPersei.dec, position.dec, 1e-9)
    }

    @Test
    fun leavesThePositionInTheSameEpoch() {
        assertEquals(thetaPersei, Precession.convert(thetaPersei, Epoch.J2000, Epoch.J2000, jd))
    }

    @Test
    fun givesTheJulianDayOfAMoment() {
        assertEquals(2451545.0, Precession.julianDay(946_728_000_000L), 1e-9)
    }

    @Test
    fun writesPositionsForPeople() {
        assertEquals("RA 18h53m35s, Dec +33°01′45″", Equatorial(283.395833, 33.029167).text())
        assertEquals("RA 00h00m00s, Dec -00°30′00″", Equatorial(359.99999, -0.5).text())
    }
}
