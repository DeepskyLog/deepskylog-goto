package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

/**
 * A mount that answers each command with the next canned answer; when they
 * run out it stays silent, and reading times out.
 */
internal class FakeTransport(
    vararg answers: String,
    // LX200's :U# and :Q# have no answer
    private val silent: Set<String> = setOf(":U#", ":Q#"),
) : MountTransport {
    val sent = mutableListOf<String>()
    private val answers = ArrayDeque(answers.toList())
    private var pending = ""

    override fun open() {}

    override fun send(command: String) {
        sent += command
        if (command !in silent) pending += answers.removeFirstOrNull() ?: ""
    }

    override fun read(): Char {
        if (pending.isEmpty()) throw SocketTimeoutException("Read timed out")
        val c = pending.first()
        pending = pending.drop(1)
        return c
    }

    override fun close() {}
}

class Lx200DriverTest {
    @Test
    fun formatsRightAscension() {
        assertEquals("00:42:44", Lx200Driver.formatRa(10.684583, true))
        assertEquals("00:42.7", Lx200Driver.formatRa(10.684583, false))
        // Rounding up to 24h gives 0h
        assertEquals("00:00:00", Lx200Driver.formatRa(359.99999, true))
    }

    @Test
    fun formatsDeclination() {
        assertEquals("+41*16:09", Lx200Driver.formatDec(41.269167, true))
        assertEquals("+41*16", Lx200Driver.formatDec(41.269167, false))
        assertEquals("-05*23:28", Lx200Driver.formatDec(-5.391111, true))
        assertEquals("-00*30:00", Lx200Driver.formatDec(-0.5, true))
    }

    @Test
    fun parsesPositions() {
        assertEquals(10.683333, Lx200Driver.parseRa("00:42:44")!!, 1e-3)
        assertEquals(10.675, Lx200Driver.parseRa("00:42.7")!!, 1e-6)
        assertEquals(41.269167, Lx200Driver.parseDec("+41*16:09")!!, 1e-5)
        assertEquals(-5.383333, Lx200Driver.parseDec("-05ß23")!!, 1e-5)
        assertNull(Lx200Driver.parseRa(""))
    }

    @Test
    fun asksForHighPrecision() {
        val transport = FakeTransport("12:00.0#", "12:00:00#")
        val driver = Lx200Driver(transport)
        driver.connect()
        assertEquals(listOf(":GR#", ":U#", ":GR#"), transport.sent)
        assertTrue(driver.highPrecision)
    }

    @Test
    fun keepsLowPrecisionWhenTheMountHasNoOther() {
        val transport = FakeTransport("12:00.0#", "12:00.0#", "1", "1", "0")
        val driver = Lx200Driver(transport)
        driver.connect()
        assertFalse(driver.highPrecision)
        driver.goTo(Equatorial(10.684583, 41.269167))
        assertEquals(listOf(":Sr00:42.7#", ":Sd+41*16#", ":MS#"), transport.sent.drop(3))
    }

    @Test
    fun slewsToTheTarget() {
        val transport = FakeTransport("12:00:00#", "1", "1", "0")
        val driver = Lx200Driver(transport)
        driver.connect()
        driver.goTo(Equatorial(10.684583, 41.269167))
        assertEquals(listOf(":GR#", ":Sr00:42:44#", ":Sd+41*16:09#", ":MS#"), transport.sent)
    }

    @Test
    fun reportsATargetBelowTheHorizon() {
        val transport = FakeTransport("12:00:00#", "1", "1", "1Object Below Horizon#")
        val driver = Lx200Driver(transport)
        driver.connect()
        val error = assertThrows(MountException::class.java) { driver.goTo(Equatorial(10.0, -80.0)) }
        assertEquals("Object Below Horizon", error.message)
    }

    @Test
    fun reportsARefusedCoordinate() {
        val transport = FakeTransport("12:00:00#", "0")
        val driver = Lx200Driver(transport)
        driver.connect()
        assertThrows(MountException::class.java) { driver.goTo(Equatorial(10.0, 10.0)) }
    }

    @Test
    fun readsThePosition() {
        val transport = FakeTransport("12:00:00#", "05:35:17#", "-05*23:28#")
        val driver = Lx200Driver(transport)
        driver.connect()
        val position = driver.position()!!
        assertEquals(83.820833, position.ra, 1e-5)
        assertEquals(-5.391111, position.dec, 1e-5)
    }
}

class Lx200TargetTest {
    @Test
    fun readsTheTargetBack() {
        val transport = FakeTransport("12:00:00#", "18:53:35#", "+33*01:45#")
        val driver = Lx200Driver(transport)
        driver.connect()
        val target = driver.target()!!
        assertEquals(listOf(":Gr#", ":Gd#"), transport.sent.drop(1))
        assertEquals(283.395833, target.ra, 1e-5)
        assertEquals(33.029167, target.dec, 1e-5)
    }

    @Test
    fun timesOutWhenTheMountDoesNotTellItsTarget() {
        val driver = Lx200Driver(FakeTransport("12:00:00#"))
        driver.connect()
        assertThrows(SocketTimeoutException::class.java) { driver.target() }
    }
}

class Lx200StopTest {
    @Test
    fun stopsTheSlew() {
        val transport = FakeTransport("12:00:00#")
        val driver = Lx200Driver(transport)
        driver.connect()
        driver.stop()
        assertEquals(":Q#", transport.sent.last())
    }
}
