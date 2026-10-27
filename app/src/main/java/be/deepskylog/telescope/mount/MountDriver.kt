package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Equatorial
import java.io.Closeable

/**
 * A connection to a telescope mount. Each protocol (LX200, NexStar, SynScan,
 * ASCOM Alpaca, …) is a driver of its own; the rest of the app only knows
 * this interface. Positions are in the epoch the mount works in
 * ([MountSettings.epoch]): the caller converts them.
 *
 * The methods block (network I/O): call them off the main thread.
 */
interface MountDriver : Closeable {
    /** Opens the connection; throws [MountException] when the mount does not answer. */
    fun connect()

    /** Where the mount points now, or null when it cannot tell. */
    fun position(): Equatorial?

    /** Slews to the position; throws [MountException] when the mount refuses. */
    fun goTo(position: Equatorial)

    /** Stops a slew. */
    fun stop()
}

class MountException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The protocols the app speaks: one driver each. */
enum class MountProtocol(val label: String, val defaultHost: String, val defaultPort: Int) {
    /** Meade LX200 over WiFi: Nexus DSC (Pro), SkyFi, OnStep, … (SkySafari's "Meade LX200 Classic"). */
    LX200_TCP("LX200 over WiFi", "10.0.0.1", 4060),
}

data class MountSettings(
    val protocol: MountProtocol = MountProtocol.LX200_TCP,
    val host: String = protocol.defaultHost,
    val port: Int = protocol.defaultPort,
    /** LX200 mounts mostly expect the equinox of the date (JNow). */
    val epoch: Epoch = Epoch.DATE,
)

object MountDrivers {
    fun create(settings: MountSettings, connector: SocketConnector): MountDriver = when (settings.protocol) {
        MountProtocol.LX200_TCP -> Lx200Driver(Lx200TcpTransport(settings.host, settings.port, connector))
    }
}
