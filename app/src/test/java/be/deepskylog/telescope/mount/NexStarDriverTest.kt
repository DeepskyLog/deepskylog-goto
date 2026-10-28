package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NexStarDriverTest {
    @Test
    fun formatsPositionsAsFractionsOfATurn() {
        assertEquals("079911A8,1D58D295", NexStarDriver.formatPosition(Equatorial(10.684583, 41.269167)))
        // A negative declination wraps around: two's complement
        assertEquals("FC2A9404", NexStarDriver.formatAngle(-5.391111))
        assertEquals("00000000", NexStarDriver.formatAngle(360.0))
    }

    @Test
    fun parsesPositions() {
        val position = NexStarDriver.parsePosition("34AB0500,12CE0500")!!
        assertEquals(74.064438, position.ra, 1e-5)
        assertEquals(26.444199, position.dec, 1e-5)
        assertEquals(-5.394287, NexStarDriver.parsePosition("00000000,FC2A0000")!!.dec, 1e-5)
        assertNull(NexStarDriver.parsePosition("34AB0500"))
        assertNull(NexStarDriver.parsePosition("XYZ,123"))
    }

    @Test
    fun checksTheProtocolOnConnecting() {
        val transport = FakeTransport("x#")
        NexStarDriver(transport).connect()
        assertEquals(listOf("Kx"), transport.sent)

        val other = NexStarDriver(FakeTransport("1"))
        assertThrows(MountException::class.java) { other.connect() }
    }

    @Test
    fun slewsWhenAligned() {
        val transport = FakeTransport("x#", "\u0001#", "#")
        val driver = NexStarDriver(transport)
        driver.connect()
        driver.goTo(Equatorial(10.684583, 41.269167))
        assertEquals(listOf("Kx", "J", "r079911A8,1D58D295"), transport.sent)
    }

    @Test
    fun refusesAMountThatIsNotAligned() {
        val transport = FakeTransport("x#", "\u0000#")
        val driver = NexStarDriver(transport)
        driver.connect()
        val error = assertThrows(MountException::class.java) { driver.goTo(Equatorial(10.0, 10.0)) }
        assertEquals("The mount is not aligned.", error.message)
        assertEquals(listOf("Kx", "J"), transport.sent)
    }

    @Test
    fun readsThePositionAndStops() {
        val transport = FakeTransport("x#", "34AB0500,12CE0500#", "#")
        val driver = NexStarDriver(transport)
        driver.connect()
        assertEquals(74.064438, driver.position()!!.ra, 1e-5)
        driver.stop()
        assertEquals("M", transport.sent.last())
    }
}
