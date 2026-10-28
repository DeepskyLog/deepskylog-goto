package be.deepskylog.telescope

import android.content.Context
import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.astro.Precession
import be.deepskylog.telescope.mount.MountDriver
import be.deepskylog.telescope.mount.MountDrivers
import be.deepskylog.telescope.mount.MountException
import be.deepskylog.telescope.mount.MountLog
import be.deepskylog.telescope.mount.MountSettings
import be.deepskylog.telescope.mount.WifiSocketConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The commands of the screens, each over a connection of its own, so the
 * mount is free for SkySafari in between. Each returns the message to show;
 * [log] keeps what went over the line.
 */
class MountCommands(private val context: Context) {
    val log = MountLog()

    // A mount that did not answer the question for its target is not asked again
    // in this session: waiting for the time-out would delay every GoTo.
    private var asksTarget = true

    suspend fun goTo(settings: MountSettings, target: GotoTarget): String = run(settings, "GoTo ${target.name}") { driver ->
        val epoch = driver.epoch ?: settings.epoch
        val position = Precession.convert(target.position, target.epoch, epoch, Precession.julianDay(System.currentTimeMillis()))
        log.note("${target.position.text()} (${target.epoch.label}) is ${position.text()} (${epoch.label})")
        driver.goTo(position)
        if (asksTarget) {
            try {
                driver.target()?.let { log.note("The mount holds the target ${it.text()}") }
            } catch (e: Exception) {
                asksTarget = false
                log.note("The mount does not tell its target (${e.message}): not asked again")
            }
        }
        "The mount slews to ${target.name}."
    }

    suspend fun stop(settings: MountSettings): String = run(settings, "Stop") {
        it.stop()
        "Stopped."
    }

    suspend fun test(settings: MountSettings): String = run(settings, "Test the connection") {
        val position = it.position() ?: return@run "Connected, but the mount gives no position."
        val epoch = when (it.epoch) {
            Epoch.J2000 -> " It works in J2000 coordinates."
            Epoch.DATE -> " It works in coordinates of the date."
            null -> ""
        }
        "Connected. The mount points at ${position.text()}.$epoch"
    }

    private suspend fun run(settings: MountSettings, what: String, command: (MountDriver) -> String): String = withContext(Dispatchers.IO) {
        log.note("$what: ${settings.protocol.label}, ${settings.host}:${settings.port}")
        val message = try {
            MountDrivers.create(settings, WifiSocketConnector(context), log).use {
                it.connect()
                command(it)
            }
        } catch (e: MountException) {
            e.message ?: "The mount refused."
        } catch (e: Exception) {
            "No connection to ${settings.host}:${settings.port}: ${e.message}"
        }
        log.note(message)
        message
    }
}
