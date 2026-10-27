package be.deepskylog.telescope

import android.content.Context
import be.deepskylog.telescope.astro.Precession
import be.deepskylog.telescope.mount.Lx200Driver
import be.deepskylog.telescope.mount.MountDriver
import be.deepskylog.telescope.mount.MountDrivers
import be.deepskylog.telescope.mount.MountException
import be.deepskylog.telescope.mount.MountSettings
import be.deepskylog.telescope.mount.WifiSocketConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The commands of the screens, each over a connection of its own, so the
 * mount is free for SkySafari in between. Each returns the message to show.
 */
class MountCommands(private val context: Context) {
    suspend fun goTo(settings: MountSettings, target: GotoTarget): String = run(settings) {
        it.goTo(Precession.convert(target.position, target.epoch, settings.epoch, Precession.julianDay(System.currentTimeMillis())))
        "The mount slews to ${target.name}."
    }

    suspend fun stop(settings: MountSettings): String = run(settings) {
        it.stop()
        "Stopped."
    }

    suspend fun test(settings: MountSettings): String = run(settings) {
        val position = it.position() ?: return@run "Connected, but the mount gives no position."
        "Connected. The mount points at RA ${Lx200Driver.formatRa(position.ra, true)}, " +
            "Dec ${Lx200Driver.formatDec(position.dec, true).replace('*', '°')}."
    }

    private suspend fun run(settings: MountSettings, command: (MountDriver) -> String): String = withContext(Dispatchers.IO) {
        try {
            MountDrivers.create(settings, WifiSocketConnector(context)).use {
                it.connect()
                command(it)
            }
        } catch (e: MountException) {
            e.message ?: "The mount refused."
        } catch (e: Exception) {
            "No connection to ${settings.host}:${settings.port}: ${e.message}"
        }
    }
}
