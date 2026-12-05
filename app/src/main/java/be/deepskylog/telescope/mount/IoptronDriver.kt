package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * iOptron's command language of 2017 and later (version 3, "RS-232 Command
 * Language 2014", which INDI's iOptron v3 driver speaks), over the WiFi of
 * the Go2Nova 8409 hand control (HAZ: 10.10.100.254:8899) or a StarFi
 * adapter. `:MountInfo#` gives the model as 4 digits without `#` (0035 is
 * the HAZ31; 8xxx/9xxx is iOptron's "special mode", which knows none of
 * these commands), `:GLS#` the status (the 18th digit 6: parked), `:GEP#` the
 * position, `:SRA` and `:Sd` set the target in 0.01″ (answer `1`), `:MS1#`
 * slews (`1`, or `0` below the altitude limit or beyond the mechanical
 * limits), `:Q#` stops (`1`).
 */
class IoptronDriver(private val transport: MountTransport) : MountDriver {
    /** The model number of `:MountInfo#`. */
    var model = ""
        private set

    override fun connect() {
        try {
            transport.open()
            transport.send(":MountInfo#")
            model = String(CharArray(4) { transport.read() })
        } catch (e: Exception) {
            throw MountException("The mount does not answer: ${e.message}", e)
        }
        if (!model.all(Char::isDigit)) throw MountException("The mount does not answer as an iOptron mount.")
        if (model[0] == '8' || model[0] == '9') {
            throw MountException("The mount is in iOptron's special mode (model $model): switch it back to the normal mode with iOptron Commander.")
        }
    }

    override fun position(): Equatorial? = parsePosition(command(":GEP#"))

    override fun goTo(position: Equatorial) {
        if (command(":GLS#").getOrNull(STATUS_DIGIT) == PARKED) throw MountException("The mount is parked: unpark it first.")
        if (answer(":SRA${formatRa(position.ra)}#") != '1') throw MountException("The mount refused the right ascension.")
        if (answer(":Sd${formatDec(position.dec)}#") != '1') throw MountException("The mount refused the declination.")
        if (answer(":MS1#") != '1') throw MountException("The object is below the altitude limit or beyond the limits of the mount.")
    }

    override fun stop() {
        answer(":Q#")
    }

    override fun close() = transport.close()

    private fun command(command: String): String {
        transport.send(command)

        return transport.readUntilHash()
    }

    private fun answer(command: String): Char {
        transport.send(command)

        return transport.read()
    }

    companion object {
        /** The system status in the answer to `:GLS#`: after the sign, the 18th digit. */
        private const val STATUS_DIGIT = 18
        private const val PARKED = '6'
        private const val TURN = 129_600_000L

        /** RA in degrees as 9 digits of 0.01″. */
        fun formatRa(ra: Double): String =
            "%09d".format(Locale.ROOT, Math.floorMod((ra * 360_000.0).roundToLong(), TURN))

        /** Declination in degrees as a sign and 8 digits of 0.01″. */
        fun formatDec(dec: Double): String =
            "%c%08d".format(Locale.ROOT, if (dec < 0) '-' else '+', (abs(dec) * 360_000.0).roundToLong())

        /** An answer to `:GEP#`: the declination (sign, 8 digits), the RA (9 digits), then side of pier and pointing state. */
        fun parsePosition(answer: String): Equatorial? {
            if (answer.length < 18) return null
            val dec = answer.substring(0, 9).toLongOrNull() ?: return null
            val ra = answer.substring(9, 18).toLongOrNull() ?: return null

            return Equatorial(ra / 360_000.0, dec / 360_000.0)
        }
    }
}
