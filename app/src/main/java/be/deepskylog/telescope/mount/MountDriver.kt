package be.deepskylog.telescope.mount

import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Equatorial
import java.io.Closeable

/**
 * A connection to a telescope mount. Each protocol (LX200, NexStar, ASCOM
 * Alpaca, …) is a driver of its own; the rest of the app only knows this
 * interface. Positions are in the epoch the mount works in ([epoch], else
 * [MountSettings.epoch]): the caller converts them.
 *
 * The methods block (network I/O): call them off the main thread.
 */
interface MountDriver : Closeable {
    /** Opens the connection; throws [MountException] when the mount does not answer. */
    fun connect()

    /** The equinox the mount says it works in, after [connect]; null when it does not say. */
    val epoch: Epoch? get() = null

    /** Where the mount points now, or null when it cannot tell. */
    fun position(): Equatorial?

    /** Slews to the position; throws [MountException] when the mount refuses. */
    fun goTo(position: Equatorial)

    /** The target the mount holds after [goTo], to check what it received; null when the protocol cannot tell. */
    fun target(): Equatorial? = null

    /** Stops a slew. */
    fun stop()
}

class MountException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The protocols the app speaks: one driver each. */
enum class MountProtocol(
    val label: String,
    val hint: String,
    val defaultHost: String,
    val defaultPort: Int,
    val defaultEpoch: Epoch,
) {
    /** SkySafari's "Meade LX200 Classic". */
    LX200_TCP(
        "LX200 over WiFi",
        "Nexus DSC (Pro) at 10.0.0.1:4060, SkyFi, OnStep and other mounts with the Meade LX200 commands.",
        "10.0.0.1", 4060, Epoch.DATE,
    ),
    NEXSTAR_TCP(
        "Celestron over WiFi",
        "Celestron mounts with the SkyPortal WiFi module (1.2.3.4:2000 in its own network; in your home network, the address your router gave it).",
        "1.2.3.4", 2000, Epoch.DATE,
    ),
    IOPTRON_TCP(
        "iOptron over WiFi",
        "iOptron mounts with the command language of 2017 and later (HAZ, HAE, CEM, GEM): the WiFi of the hand control or StarFi, 10.10.100.254:8899.",
        "10.10.100.254", 8899, Epoch.DATE,
    ),
    ALPACA(
        "ASCOM Alpaca",
        "A mount behind ASCOM Remote, or one that speaks Alpaca itself. It says which coordinates it expects.",
        "", 11111, Epoch.DATE,
    ),
}

data class MountSettings(
    val protocol: MountProtocol = MountProtocol.LX200_TCP,
    val host: String = protocol.defaultHost,
    val port: Int = protocol.defaultPort,
    /** For a mount that does not say: LX200 and NexStar mounts mostly expect the equinox of the date (JNow). */
    val epoch: Epoch = protocol.defaultEpoch,
    /** The device number of an Alpaca server with more than one telescope. */
    val device: Int = 0,
)

object MountDrivers {
    fun create(settings: MountSettings, connector: SocketConnector, log: MountLog): MountDriver = when (settings.protocol) {
        MountProtocol.LX200_TCP -> Lx200Driver(LoggingTransport(TcpTransport(settings.host, settings.port, connector), log))
        MountProtocol.NEXSTAR_TCP -> NexStarDriver(LoggingTransport(TcpTransport(settings.host, settings.port, connector), log))
        MountProtocol.IOPTRON_TCP -> IoptronDriver(LoggingTransport(TcpTransport(settings.host, settings.port, connector), log))
        MountProtocol.ALPACA -> AlpacaDriver(AlpacaHttpClient(settings.host, settings.port, settings.device, connector, log))
    }
}
