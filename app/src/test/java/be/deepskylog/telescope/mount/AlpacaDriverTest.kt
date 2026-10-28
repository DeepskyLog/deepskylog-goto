package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Equatorial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** An Alpaca telescope that answers from a table of properties. */
private class FakeAlpaca(vararg values: Pair<String, AlpacaResponse>) : AlpacaClient {
    val calls = mutableListOf<String>()
    val values = mutableMapOf(*values)

    override fun get(name: String): AlpacaResponse {
        calls += "GET $name"
        return values[name] ?: AlpacaResponse(null, 0x400, "Property $name is not implemented")
    }

    override fun put(name: String, parameters: Map<String, String>): AlpacaResponse {
        calls += "PUT $name ${parameters.entries.joinToString("&") { "${it.key}=${it.value}" }}".trim()
        return values[name] ?: AlpacaResponse(null)
    }
}

class AlpacaDriverTest {
    @Test
    fun takesTheEquinoxOfTheMount() {
        val j2000 = AlpacaDriver(FakeAlpaca("equatorialsystem" to AlpacaResponse(2)))
        j2000.connect()
        assertEquals(Epoch.J2000, j2000.epoch)

        val date = AlpacaDriver(FakeAlpaca("equatorialsystem" to AlpacaResponse(1)))
        date.connect()
        assertEquals(Epoch.DATE, date.epoch)

        // 0 is "other": the setting decides
        val other = AlpacaDriver(FakeAlpaca("equatorialsystem" to AlpacaResponse(0)))
        other.connect()
        assertNull(other.epoch)
    }

    @Test
    fun connectsTheDevice() {
        val alpaca = FakeAlpaca()
        AlpacaDriver(alpaca).connect()
        assertEquals("PUT connected Connected=true", alpaca.calls.first())
    }

    @Test
    fun reportsAMountThatRefusesTheConnection() {
        val driver = AlpacaDriver(FakeAlpaca("connected" to AlpacaResponse(null, 0x407, "The mount is switched off")))
        val error = assertThrows(MountException::class.java) { driver.connect() }
        assertEquals("The mount is switched off", error.message)
    }

    @Test
    fun slewsInHoursAndTurnsTrackingOn() {
        val alpaca = FakeAlpaca("atpark" to AlpacaResponse(false), "tracking" to AlpacaResponse(false))
        val driver = AlpacaDriver(alpaca)
        driver.connect()
        driver.goTo(Equatorial(283.5, 33.0))
        assertTrue("PUT tracking Tracking=true" in alpaca.calls)
        assertEquals("PUT slewtocoordinatesasync RightAscension=18.9&Declination=33.0", alpaca.calls.last())
    }

    @Test
    fun leavesTrackingAloneWhenItIsOn() {
        val alpaca = FakeAlpaca("atpark" to AlpacaResponse(false), "tracking" to AlpacaResponse(true))
        AlpacaDriver(alpaca).goTo(Equatorial(10.0, 10.0))
        assertFalse(alpaca.calls.any { it.startsWith("PUT tracking") })
    }

    @Test
    fun refusesAParkedMount() {
        val alpaca = FakeAlpaca("atpark" to AlpacaResponse(true))
        val error = assertThrows(MountException::class.java) { AlpacaDriver(alpaca).goTo(Equatorial(10.0, 10.0)) }
        assertEquals("The mount is parked: unpark it first.", error.message)
        assertFalse(alpaca.calls.any { it.contains("slewtocoordinatesasync") })
    }

    @Test
    fun reportsARefusedSlew() {
        val alpaca = FakeAlpaca("slewtocoordinatesasync" to AlpacaResponse(null, 0x401, "Below the horizon limit"))
        val error = assertThrows(MountException::class.java) { AlpacaDriver(alpaca).goTo(Equatorial(10.0, -80.0)) }
        assertEquals("Below the horizon limit", error.message)
    }

    @Test
    fun readsThePositionAndTheTarget() {
        val alpaca = FakeAlpaca(
            "rightascension" to AlpacaResponse(5.5),
            "declination" to AlpacaResponse(-5.25),
            "targetrightascension" to AlpacaResponse(18.9),
            "targetdeclination" to AlpacaResponse(33),
        )
        val driver = AlpacaDriver(alpaca)
        assertEquals(Equatorial(82.5, -5.25), driver.position())
        assertEquals(283.5, driver.target()!!.ra, 1e-9)
        assertEquals(33.0, driver.target()!!.dec, 1e-9)
    }

    @Test
    fun hasNoTargetWhenTheMountCannotTell() {
        assertNull(AlpacaDriver(FakeAlpaca()).target())
    }

    @Test
    fun stops() {
        val alpaca = FakeAlpaca()
        AlpacaDriver(alpaca).stop()
        assertEquals("PUT abortslew", alpaca.calls.single())
    }

    @Test
    fun parsesTheAnswers() {
        val answer = AlpacaResponse.parse("""{"Value":18.9,"ClientTransactionID":3,"ServerTransactionID":7,"ErrorNumber":0,"ErrorMessage":""}""")
        assertEquals(18.9, (answer.value as Number).toDouble(), 1e-12)
        assertTrue(answer.isOk)

        val error = AlpacaResponse.parse("""{"ClientTransactionID":3,"ServerTransactionID":8,"ErrorNumber":1025,"ErrorMessage":"Not implemented"}""")
        assertNull(error.value)
        assertEquals(1025, error.errorNumber)
        assertEquals("Not implemented", error.errorMessage)
    }
}

class HttpResponseTest {
    @Test
    fun readsStatusAndBody() {
        val (status, body) = HttpResponse.parse("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 11\r\n\r\n{\"Value\":1}".toByteArray())
        assertEquals(200, status)
        assertEquals("{\"Value\":1}", body)
    }

    @Test
    fun joinsChunks() {
        val (_, body) = HttpResponse.parse("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\n{\"Val\r\n6\r\nue\":1}\r\n0\r\n\r\n".toByteArray())
        assertEquals("{\"Value\":1}", body)
    }

    @Test
    fun stopsReadingAtContentLength() {
        // A server that keeps the connection open: reading must not wait for the end
        val stream = object : java.io.InputStream() {
            private val bytes = "HTTP/1.1 400 Bad Request\r\nContent-Length: 3\r\n\r\nBad".toByteArray()
            private var at = 0

            override fun read(): Int = if (at < bytes.size) bytes[at++].toInt() else throw AssertionError("read past the body")

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (at >= bytes.size) throw AssertionError("read past the body")
                val n = minOf(len, bytes.size - at)
                System.arraycopy(bytes, at, b, off, n)
                at += n
                return n
            }
        }
        assertEquals(400 to "Bad", HttpResponse.parse(HttpResponse.read(stream)))
    }

    @Test
    fun refusesSomethingElse() {
        assertThrows(MountException::class.java) { HttpResponse.parse("1#".toByteArray()) }
    }
}
