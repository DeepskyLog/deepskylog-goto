package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class IoptronDriverTest {
    // :GLS# of a HAZ31 at longitude 4.7° E, latitude 50.9° N (+ 90°), GPS data, sidereal rate,
    // 64x, time from the hand control, northern hemisphere; system status 1 tracking, 6 parked
    private fun status(system: Char) = "+01692000" + "50724000" + "2" + system + "0" + "5" + "2" + "1" + "#"
    private val tracking = status('1')
    private val parked = status('6')

    @Test
    fun readsTheStatusDigit() {
        assertEquals(23, tracking.length - 1)
        assertEquals('6', parked[18])
    }

    @Test
    fun formatsPositionsInHundredthsOfAnArcsecond() {
        assertEquals("003846450", IoptronDriver.formatRa(10.684583))
        assertEquals("000000000", IoptronDriver.formatRa(359.999999))
        assertEquals("+14856900", IoptronDriver.formatDec(41.269167))
        assertEquals("-01940800", IoptronDriver.formatDec(-5.391111))
    }

    @Test
    fun parsesThePosition() {
        // Declination first, then RA, side of pier and pointing state
        val position = IoptronDriver.parsePosition("+1189050010202250021")!!
        assertEquals(283.395833, position.ra, 1e-5)
        assertEquals(33.029167, position.dec, 1e-5)
        assertEquals(-5.391111, IoptronDriver.parsePosition("-0194080000384645021")!!.dec, 1e-5)
        assertNull(IoptronDriver.parsePosition("+11890500"))
    }

    @Test
    fun readsTheModelOnConnecting() {
        val transport = FakeTransport("0035")
        val driver = IoptronDriver(transport)
        driver.connect()
        assertEquals(listOf(":MountInfo#"), transport.sent)
        assertEquals("0035", driver.model)
    }

    @Test
    fun refusesTheSpecialMode() {
        val error = assertThrows(MountException::class.java) { IoptronDriver(FakeTransport("8035")).connect() }
        assertEquals(true, error.message!!.contains("special mode"))
    }

    @Test
    fun refusesAnotherProtocol() {
        assertThrows(MountException::class.java) { IoptronDriver(FakeTransport("12:00:00#")).connect() }
    }

    @Test
    fun slewsToTheTarget() {
        val transport = FakeTransport("0035", tracking, "1", "1", "1")
        val driver = IoptronDriver(transport)
        driver.connect()
        driver.goTo(Equatorial(10.684583, 41.269167))
        assertEquals(listOf(":MountInfo#", ":GLS#", ":SRA003846450#", ":Sd+14856900#", ":MS1#"), transport.sent)
    }

    @Test
    fun refusesAParkedMount() {
        val transport = FakeTransport("0035", parked)
        val driver = IoptronDriver(transport)
        driver.connect()
        val error = assertThrows(MountException::class.java) { driver.goTo(Equatorial(10.0, 10.0)) }
        assertEquals("The mount is parked: unpark it first.", error.message)
        assertEquals(":GLS#", transport.sent.last())
    }

    @Test
    fun reportsATargetBeyondTheLimits() {
        val transport = FakeTransport("0035", tracking, "1", "1", "0")
        val driver = IoptronDriver(transport)
        driver.connect()
        assertThrows(MountException::class.java) { driver.goTo(Equatorial(10.0, -80.0)) }
    }

    @Test
    fun readsThePositionAndStops() {
        val transport = FakeTransport("0035", "+1189050010202250021#", "1", silent = emptySet())
        val driver = IoptronDriver(transport)
        driver.connect()
        assertEquals(283.395833, driver.position()!!.ra, 1e-5)
        driver.stop()
        assertEquals(":Q#", transport.sent.last())
    }
}
