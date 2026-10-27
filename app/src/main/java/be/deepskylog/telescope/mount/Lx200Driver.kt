package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import java.io.Closeable
import kotlin.math.abs
import kotlin.math.roundToLong

/** The byte stream to an LX200 mount: TCP now, a serial line or Bluetooth later. */
interface Lx200Transport : Closeable {
    fun open()

    fun send(command: String)

    /** One character of the answer. */
    fun read(): Char

    /** The answer up to (without) the closing '#'. */
    fun readUntilHash(): String {
        val answer = StringBuilder()
        while (true) {
            val c = read()
            if (c == '#') return answer.toString()
            answer.append(c)
        }
    }
}

/**
 * The Meade LX200 command set, as SkySafari's "Meade LX200 Classic" speaks it
 * to the Nexus DSC: `:Sr` and `:Sd` set the target (answer `1`, or `0` when
 * refused), `:MS#` slews (answer `0`, or `1`/`2` followed by a message and
 * `#` when the target is below the horizon or a limit), `:GR#` and `:GD#`
 * read the position, `:Q#` stops a slew. Mounts answer in low (`HH:MM.T`, `sDD*MM`) or high
 * precision (`HH:MM:SS`, `sDD*MM:SS`); `:U#` toggles it, and the driver asks
 * for high precision and writes the target in the precision the mount uses.
 */
class Lx200Driver(private val transport: Lx200Transport) : MountDriver {
    var highPrecision = true
        private set

    override fun connect() {
        try {
            transport.open()
            if (!isHighPrecision(command(":GR#"))) {
                transport.send(":U#")
                highPrecision = isHighPrecision(command(":GR#"))
            }
        } catch (e: MountException) {
            throw e
        } catch (e: Exception) {
            throw MountException("The mount does not answer: ${e.message}", e)
        }
    }

    override fun position(): Equatorial? {
        val ra = parseRa(command(":GR#")) ?: return null
        val dec = parseDec(command(":GD#")) ?: return null

        return Equatorial(ra, dec)
    }

    override fun goTo(position: Equatorial) {
        transport.send(":Sr${formatRa(position.ra, highPrecision)}#")
        if (transport.read() != '1') throw MountException("The mount refused the right ascension.")
        transport.send(":Sd${formatDec(position.dec, highPrecision)}#")
        if (transport.read() != '1') throw MountException("The mount refused the declination.")

        transport.send(":MS#")
        when (val answer = transport.read()) {
            '0' -> return
            '1', '2' -> {
                val message = transport.readUntilHash().trim()
                throw MountException(message.ifEmpty { if (answer == '1') "The object is below the horizon." else "The object is beyond a limit of the mount." })
            }
            else -> throw MountException("Unexpected answer of the mount to the GoTo: '$answer'.")
        }
    }

    // :Q# has no answer
    override fun stop() = transport.send(":Q#")

    override fun close() = transport.close()

    private fun command(command: String): String {
        transport.send(command)

        return transport.readUntilHash()
    }

    companion object {
        private val NUMBERS = Regex("""([+-])?(\d+)\D+(\d+(?:\.\d+)?)(?:\D+(\d+(?:\.\d+)?))?""")

        fun isHighPrecision(ra: String): Boolean = ra.trim().count { it == ':' } >= 2

        /** RA in degrees as `HH:MM:SS` or `HH:MM.T`. */
        fun formatRa(ra: Double, high: Boolean): String {
            val hours = ((ra % 360.0 + 360.0) % 360.0) / 15.0
            return if (high) {
                val s = (hours * 3600).roundToLong() % 86_400
                "%02d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
            } else {
                val tenths = (hours * 600).roundToLong() % 14_400
                "%02d:%02d.%d".format(tenths / 600, tenths / 10 % 60, tenths % 10)
            }
        }

        /** Declination in degrees as `sDD*MM:SS` or `sDD*MM`. */
        fun formatDec(dec: Double, high: Boolean): String {
            val sign = if (dec < 0) '-' else '+'
            return if (high) {
                val s = (abs(dec) * 3600).roundToLong()
                "%c%02d*%02d:%02d".format(sign, s / 3600, s / 60 % 60, s % 60)
            } else {
                val m = (abs(dec) * 60).roundToLong()
                "%c%02d*%02d".format(sign, m / 60, m % 60)
            }
        }

        /** An answer to `:GR#` in degrees. */
        fun parseRa(answer: String): Double? {
            val match = NUMBERS.find(answer) ?: return null
            val (_, h, m, s) = match.destructured
            return (h.toDouble() + m.toDouble() / 60 + (s.toDoubleOrNull() ?: 0.0) / 3600) * 15.0
        }

        /** An answer to `:GD#` in degrees; the degree sign may be `*`, `ß` or `'`. */
        fun parseDec(answer: String): Double? {
            val match = NUMBERS.find(answer) ?: return null
            val (sign, d, m, s) = match.destructured
            val value = d.toDouble() + m.toDouble() / 60 + (s.toDoubleOrNull() ?: 0.0) / 3600
            return if (sign == "-") -value else value
        }
    }
}
