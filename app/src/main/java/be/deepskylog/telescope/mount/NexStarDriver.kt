package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Equatorial
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Celestron's NexStar hand control protocol, which the SkyPortal WiFi module
 * (1.2.3.4:2000 in the network of its own) passes on to the hand control or
 * the mount: `Kx` echoes `x#`, `e` gives the precise position as fractions
 * of a turn in hexadecimal (`34AB0500,12CE0500#`), `J` tells whether the
 * mount is aligned (1 or 0, as a byte or a digit, then `#`),
 * `r34AB0500,12CE0500` slews (answer `#`) and `M` cancels a GoTo. Sky-Watcher's
 * SynScan hand controls speak the same commands.
 */
class NexStarDriver(private val transport: MountTransport) : MountDriver {
    override fun connect() {
        try {
            transport.open()
            if (command("Kx") != "x") throw MountException("The mount does not answer as a NexStar hand control.")
        } catch (e: MountException) {
            throw e
        } catch (e: Exception) {
            throw MountException("The mount does not answer: ${e.message}", e)
        }
    }

    override fun position(): Equatorial? = parsePosition(command("e"))

    override fun goTo(position: Equatorial) {
        if (command("J") !in ALIGNED) throw MountException("The mount is not aligned.")
        command("r${formatPosition(position)}")
    }

    override fun stop() {
        command("M")
    }

    override fun close() = transport.close()

    private fun command(command: String): String {
        transport.send(command)

        return transport.readUntilHash()
    }

    companion object {
        private const val TURN = 4_294_967_296.0
        private val ALIGNED = setOf("1", "\u0001")

        /** An angle in degrees as a fraction of a turn: 8 hexadecimal digits. */
        fun formatAngle(degrees: Double): String =
            "%08X".format(Locale.ROOT, (degrees / 360.0 * TURN).roundToLong() and 0xFFFF_FFFFL)

        fun formatPosition(position: Equatorial): String =
            "${formatAngle((position.ra % 360.0 + 360.0) % 360.0)},${formatAngle(position.dec)}"

        /** An answer to `e` in degrees; a declination above 180° is negative. */
        fun parsePosition(answer: String): Equatorial? {
            val parts = answer.trim().split(',')
            if (parts.size != 2) return null
            val ra = parts[0].toLongOrNull(16)?.let { it / TURN * 360.0 } ?: return null
            val dec = parts[1].toLongOrNull(16)?.let { it / TURN * 360.0 } ?: return null

            return Equatorial(ra, if (dec > 180.0) dec - 360.0 else dec)
        }
    }
}
