package be.deepskylog.telescope.mount

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class MountLogTest {
    @Test
    fun showsControlCharactersAsCodes() {
        assertEquals("""\x01#""", MountLog.printable("\u0001#"))
        assertEquals("""+89\xDF51:20#""", MountLog.printable("+89ß51:20#"))
    }

    @Test
    fun keepsTheLastLines() {
        val log = MountLog(capacity = 2)
        log.note("one")
        log.note("two")
        log.note("three")
        assertEquals(listOf("two", "three"), log.entries().map { it.text })
    }

    @Test
    fun writesLinesWithTimeAndDirection() {
        val log = MountLog(clock = { 0L })
        log.sent(":GR#")
        assertTrue(MountLog.line(log.entries().single()).endsWith(" → :GR#"))
    }

    @Test
    fun logsEachCommandAndItsAnswer() {
        val log = MountLog()
        val transport = LoggingTransport(FakeTransport("12:00:00#", "1", "1", "0"), log)
        val driver = Lx200Driver(transport)
        driver.connect()
        driver.goTo(be.deepskylog.telescope.astro.Equatorial(10.684583, 41.269167))
        driver.close()
        assertEquals(
            listOf("→ :GR#", "← 12:00:00#", "→ :Sr00:42:44#", "← 1", "→ :Sd+41*16:09#", "← 1", "→ :MS#", "← 0"),
            log.entries().map { "${it.kind.mark} ${it.text}" },
        )
    }

    @Test
    fun logsWhatArrivedBeforeATimeOut() {
        val log = MountLog()
        val transport = LoggingTransport(FakeTransport("12:0"), log)
        transport.send(":GR#")
        assertThrows(SocketTimeoutException::class.java) { transport.readUntilHash() }
        assertEquals(listOf("→ :GR#", "← 12:0"), log.entries().map { "${it.kind.mark} ${it.text}" })
    }
}
