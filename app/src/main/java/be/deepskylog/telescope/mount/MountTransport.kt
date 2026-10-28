package be.deepskylog.telescope.mount

import java.io.Closeable

/**
 * The byte stream to a mount that speaks a serial protocol (LX200, NexStar):
 * TCP now, a serial line or Bluetooth later. A character is one byte (Latin-1).
 */
interface MountTransport : Closeable {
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
 * Writes what goes over [transport] into [log]: each command, and each answer
 * up to its '#' or, for answers without one (LX200's `1`), up to the next
 * command. What arrived before a time-out is logged too.
 */
class LoggingTransport(private val transport: MountTransport, private val log: MountLog) : MountTransport {
    private val answer = StringBuilder()

    override fun open() = transport.open()

    override fun send(command: String) {
        flush()
        log.sent(command)
        transport.send(command)
    }

    override fun read(): Char {
        val c = try {
            transport.read()
        } catch (e: Exception) {
            flush()
            throw e
        }
        answer.append(c)
        if (c == '#') flush()

        return c
    }

    override fun close() {
        flush()
        transport.close()
    }

    private fun flush() {
        if (answer.isEmpty()) return
        log.received(answer.toString())
        answer.clear()
    }
}
