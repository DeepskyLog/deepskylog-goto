package be.deepskylog.telescope.mount

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the app sent to the mount, what the mount answered and notes of the
 * app (the target before and after the epoch conversion, the outcome), so a
 * GoTo that fails or lands elsewhere can be traced. Control characters are
 * shown as `\xNN`. Keeps the last [capacity] lines, in memory only.
 */
class MountLog(private val capacity: Int = 300, private val clock: () -> Long = System::currentTimeMillis) {
    enum class Kind(val mark: String) { SENT("→"), RECEIVED("←"), NOTE("·") }

    data class Entry(val time: Long, val kind: Kind, val text: String)

    private val entries = ArrayDeque<Entry>()

    @Synchronized
    fun add(kind: Kind, text: String) {
        entries.addLast(Entry(clock(), kind, text))
        while (entries.size > capacity) entries.removeFirst()
    }

    fun sent(text: String) = add(Kind.SENT, printable(text))

    fun received(text: String) = add(Kind.RECEIVED, printable(text))

    fun note(text: String) = add(Kind.NOTE, text)

    @Synchronized
    fun entries(): List<Entry> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()

    /** The whole log as plain text, to paste into a mail or an issue. */
    fun text(): String = entries().joinToString("\n", transform = ::line)

    companion object {
        fun line(entry: Entry): String =
            "${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(entry.time))} ${entry.kind.mark} ${entry.text}"

        fun printable(text: String): String = buildString {
            text.forEach { c -> if (c.code in 32..126) append(c) else append("\\x%02X".format(Locale.ROOT, c.code and 0xFF)) }
        }
    }
}
