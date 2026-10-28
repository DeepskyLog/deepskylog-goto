package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Equatorial
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.URLEncoder

/** The answer to one Alpaca call: the value, or the device's error. */
data class AlpacaResponse(val value: Any?, val errorNumber: Int = 0, val errorMessage: String = "") {
    val isOk: Boolean get() = errorNumber == 0

    companion object {
        fun parse(json: String): AlpacaResponse {
            val answer = JSONObject(json)

            return AlpacaResponse(
                answer.opt("Value").takeUnless { it == JSONObject.NULL },
                answer.optInt("ErrorNumber"),
                answer.optString("ErrorMessage"),
            )
        }
    }
}

/** The calls of an Alpaca telescope: GET reads a property, PUT sets one or runs a method. */
interface AlpacaClient : Closeable {
    fun get(name: String): AlpacaResponse

    fun put(name: String, parameters: Map<String, String> = emptyMap()): AlpacaResponse

    override fun close() {}
}

/**
 * An ASCOM Alpaca telescope (`/api/v1/telescope/{device}/…`): any mount with
 * an ASCOM driver behind ASCOM Remote, and mounts and servers that speak
 * Alpaca themselves. The mount tells which equinox it works in
 * (`equatorialsystem`: 1 of the date, 2 J2000), so [epoch] overrides the
 * setting. Right ascensions are in hours. The app never sets `Connected` to
 * false: other programs may share the device.
 */
class AlpacaDriver(private val client: AlpacaClient) : MountDriver {
    override var epoch: Epoch? = null
        private set

    override fun connect() {
        check(client.put("connected", mapOf("Connected" to "true")))
        val system = client.get("equatorialsystem")
        epoch = when ((system.value as? Number)?.toInt()) {
            1 -> Epoch.DATE
            2 -> Epoch.J2000
            else -> null
        }
    }

    override fun position(): Equatorial? = equatorial("rightascension", "declination")

    override fun goTo(position: Equatorial) {
        if (client.get("atpark").value == true) throw MountException("The mount is parked: unpark it first.")
        // Most mounts refuse a slew without tracking
        if (client.get("tracking").value == false) client.put("tracking", mapOf("Tracking" to "true"))
        check(
            client.put(
                "slewtocoordinatesasync",
                mapOf(
                    "RightAscension" to ((position.ra % 360.0 + 360.0) % 360.0 / 15.0).toString(),
                    "Declination" to position.dec.toString(),
                ),
            ),
        )
    }

    override fun stop() = check(client.put("abortslew"))

    override fun target(): Equatorial? = equatorial("targetrightascension", "targetdeclination")

    override fun close() = client.close()

    private fun equatorial(ra: String, dec: String): Equatorial? {
        val hours = number(client.get(ra)) ?: return null
        val degrees = number(client.get(dec)) ?: return null

        return Equatorial(hours * 15.0, degrees)
    }

    private fun number(response: AlpacaResponse): Double? =
        if (response.isOk) (response.value as? Number)?.toDouble() else null

    private fun check(response: AlpacaResponse) {
        if (!response.isOk) {
            throw MountException(response.errorMessage.ifEmpty { "The mount refused (Alpaca error ${response.errorNumber})." })
        }
    }
}

/**
 * Alpaca over HTTP/1.0 on a socket of the WiFi network, one connection per
 * call. Not HttpURLConnection: the release build allows no plain HTTP
 * (DeepskyLog is https only), and a device on the local network has no https.
 */
class AlpacaHttpClient(
    private val host: String,
    private val port: Int,
    private val device: Int,
    private val connector: SocketConnector,
    private val log: MountLog,
    private val timeoutMs: Int = 5000,
) : AlpacaClient {
    private var transaction = 0

    override fun get(name: String): AlpacaResponse = call("GET", name, emptyMap())

    override fun put(name: String, parameters: Map<String, String>): AlpacaResponse = call("PUT", name, parameters)

    private fun call(method: String, name: String, parameters: Map<String, String>): AlpacaResponse {
        transaction++
        val path = "/api/v1/telescope/$device/$name"
        val form = (parameters + mapOf("ClientID" to CLIENT_ID.toString(), "ClientTransactionID" to transaction.toString()))
            .entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
        log.sent("$method $name ${parameters.entries.joinToString(" ") { "${it.key}=${it.value}" }}".trim())

        val request = if (method == "GET") {
            "GET $path?$form HTTP/1.0\r\nHost: $host:$port\r\nAccept: application/json\r\nConnection: close\r\n\r\n"
        } else {
            "PUT $path HTTP/1.0\r\nHost: $host:$port\r\nAccept: application/json\r\nConnection: close\r\n" +
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: ${form.length}\r\n\r\n$form"
        }
        val (status, body) = connector.connect(host, port, timeoutMs).use { socket ->
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.UTF_8))
                flush()
            }
            HttpResponse.parse(HttpResponse.read(socket.getInputStream()))
        }
        log.received(if (status == 200) body.trim().take(300) else "HTTP $status ${body.trim().take(200)}")
        if (status != 200) throw MountException("The mount answered HTTP $status: ${body.trim().take(200)}")

        return AlpacaResponse.parse(body)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        /** Alpaca asks each client for a number of its own. */
        private val CLIENT_ID = (1..65_535).random()
    }
}

/** A minimal HTTP response reader: the status and the body, with or without chunks. */
object HttpResponse {
    /** Reads until the server closes the connection or the body is as long as Content-Length. */
    fun read(input: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            bytes.write(buffer, 0, n)
            if (isComplete(bytes.toByteArray())) break
        }

        return bytes.toByteArray()
    }

    fun parse(response: ByteArray): Pair<Int, String> {
        val text = String(response, Charsets.UTF_8)
        val end = text.indexOf("\r\n\r\n")
        if (end < 0) throw MountException("The mount gave no HTTP answer.")
        val headers = text.substring(0, end).split("\r\n")
        val status = headers.first().split(' ').getOrNull(1)?.toIntOrNull()
            ?: throw MountException("The mount gave no HTTP answer.")
        val body = text.substring(end + 4)
        val chunked = headers.any { it.lowercase().replace(" ", "") == "transfer-encoding:chunked" }

        return status to if (chunked) unchunk(body) else body
    }

    private fun isComplete(response: ByteArray): Boolean {
        val text = String(response, Charsets.ISO_8859_1)
        val end = text.indexOf("\r\n\r\n")
        if (end < 0) return false
        val length = text.substring(0, end).split("\r\n")
            .firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: return false

        return response.size - end - 4 >= length
    }

    private fun unchunk(body: String): String {
        val result = StringBuilder()
        var rest = body
        while (true) {
            val line = rest.substringBefore("\r\n")
            val size = line.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) break
            rest = rest.substringAfter("\r\n")
            result.append(rest, 0, minOf(size, rest.length))
            rest = rest.drop(size).removePrefix("\r\n")
        }

        return result.toString()
    }
}
