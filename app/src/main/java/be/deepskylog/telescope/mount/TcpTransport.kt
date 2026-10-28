package be.deepskylog.telescope.mount

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/** Opens the TCP connection to the mount. */
fun interface SocketConnector {
    fun connect(host: String, port: Int, timeoutMs: Int): Socket
}

/**
 * Connects over the WiFi network. The WiFi of the Nexus DSC has no internet,
 * so Android keeps mobile data as the default network and an ordinary socket
 * to 10.0.0.1 would go out over mobile data: the socket is made by the WiFi
 * network's own socket factory. Without WiFi (the emulator, a test against a
 * computer) it falls back to the default network.
 */
class WifiSocketConnector(context: Context) : SocketConnector {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override fun connect(host: String, port: Int, timeoutMs: Int): Socket {
        @Suppress("DEPRECATION") // the callback API is asynchronous; this is called off the main thread
        val wifi = connectivity.allNetworks.firstOrNull {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        val socket = wifi?.socketFactory?.createSocket() ?: Socket()
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = timeoutMs
        socket.tcpNoDelay = true

        return socket
    }
}

/** A serial protocol over TCP: the Nexus DSC, Celestron's SkyPortal WiFi module, … */
class TcpTransport(
    private val host: String,
    private val port: Int,
    private val connector: SocketConnector,
    private val timeoutMs: Int = 3000,
) : MountTransport {
    private var socket: Socket? = null
    private lateinit var input: InputStream
    private lateinit var output: OutputStream

    override fun open() {
        val opened = connector.connect(host, port, timeoutMs)
        socket = opened
        input = opened.getInputStream()
        output = opened.getOutputStream()
    }

    override fun send(command: String) {
        output.write(command.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    override fun read(): Char {
        val b = input.read()
        if (b < 0) throw MountException("The mount closed the connection.")
        // Latin-1: some mounts write the degree sign as 0xDF ('ß')
        return b.toChar()
    }

    override fun close() {
        socket?.close()
        socket = null
    }
}
