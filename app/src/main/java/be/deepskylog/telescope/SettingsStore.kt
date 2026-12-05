package be.deepskylog.telescope

import android.content.Context
import androidx.core.content.edit
import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.mount.MountProtocol
import be.deepskylog.telescope.mount.MountSettings

/** The mount settings, the DeepskyLog site and a login in progress, kept on the device. */
class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("mount", Context.MODE_PRIVATE)

    /** https://test.deepskylog.org; the debug build the computer (res/values/site.xml of src/debug) */
    private val defaultSite = context.getString(R.string.default_site)

    fun load(): MountSettings {
        val protocol = runCatching { MountProtocol.valueOf(preferences.getString("protocol", null)!!) }
            .getOrDefault(MountProtocol.LX200_TCP)

        return MountSettings(
            protocol = protocol,
            host = preferences.getString("host", null) ?: protocol.defaultHost,
            port = preferences.getInt("port", protocol.defaultPort),
            epoch = runCatching { Epoch.valueOf(preferences.getString("epoch", null)!!) }.getOrDefault(protocol.defaultEpoch),
            device = preferences.getInt("device", 0),
        )
    }

    fun save(settings: MountSettings) {
        preferences.edit {
            putString("protocol", settings.protocol.name)
            putString("host", settings.host)
            putInt("port", settings.port)
            putString("epoch", settings.epoch.name)
            putInt("device", settings.device)
        }
    }

    /** The address of DeepskyLog, without a closing slash. */
    var site: String
        get() = preferences.getString("site", null) ?: defaultSite
        set(value) = preferences.edit { putString("site", value.trim().trimEnd('/').ifEmpty { defaultSite }) }

    /** The secret of the login with Google or GitHub in progress (AppLogin). */
    var loginVerifier: String?
        get() = preferences.getString("login_verifier", null)
        set(value) = preferences.edit { putString("login_verifier", value) }
}
