package be.deepskylog.telescope.ui

import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import be.deepskylog.telescope.GotoTarget
import be.deepskylog.telescope.astro.Epoch
import be.deepskylog.telescope.mount.MountLog
import be.deepskylog.telescope.mount.MountProtocol
import be.deepskylog.telescope.mount.MountSettings

/** Red on black, as DeepskyLog's night mode, so the screen keeps dark adaptation. */
@Composable
fun NightTheme(content: @Composable () -> Unit) {
    val red = Color(0xFFB91C1C)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = red,
            onPrimary = Color(0xFFFFE4E4),
            secondary = Color(0xFF7F1D1D),
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLow = Color(0xFF0B0F17),
            onBackground = Color(0xFFF87171),
            onSurface = Color(0xFFF87171),
            onSurfaceVariant = Color(0xFFB45454),
            outline = Color(0xFF7F1D1D),
            outlineVariant = Color(0xFF3F1010),
        ),
        content = content,
    )
}

/** What the screen shows and does; the activity owns it. */
interface AppState {
    val target: GotoTarget?
    val status: String
    val busy: Boolean
    val mount: MountSettings
    val site: String
    /** Why the page did not open, or "" */
    val pageError: String
    /** What went to and came from the mount, oldest first */
    val log: List<MountLog.Entry>
    fun lists()
    fun goTo(target: GotoTarget)
    fun stop()
    fun dismiss()
    fun test()
    fun saveMount(settings: MountSettings)
    fun copyLog()
    fun clearLog()
    fun saveSite(site: String)
}

/**
 * DeepskyLog in a web view under a slim bar: "Lists" opens the lists to take
 * to the telescope, "Mount" the mount settings. A GoTo shows its target, the
 * mount's answer and Stop at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(webView: WebView, state: AppState) {
    var showSettings by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = state::lists) { Text("Lists") }
                Box(Modifier.weight(1f))
                TextButton(onClick = { showSettings = true }) { Text("Mount") }
            }
            HorizontalDivider()
            if (state.pageError.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(state.pageError)
                    Text("Check the address of DeepskyLog under Mount, and the connection.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = state::lists) { Text("Try again") }
                        OutlinedButton(onClick = { showSettings = true }) { Text("Mount") }
                    }
                }
                HorizontalDivider()
            }
            AndroidView(factory = { webView }, modifier = Modifier.weight(1f).fillMaxWidth())
            if (state.target != null || state.status.isNotEmpty()) {
                HorizontalDivider()
                GotoBar(state)
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            MountSettingsPanel(state)
        }
    }
}

@Composable
private fun GotoBar(state: AppState) {
    val target = state.target
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (target != null) {
            Text(target.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (state.status.isNotEmpty()) Text(state.status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (target != null) {
                Button(onClick = { state.goTo(target) }, enabled = !state.busy, modifier = Modifier.weight(1f).height(56.dp)) {
                    Text("GoTo", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            OutlinedButton(onClick = state::stop, modifier = Modifier.weight(1f).height(56.dp)) {
                Text("Stop", fontSize = 18.sp)
            }
            TextButton(onClick = state::dismiss, modifier = Modifier.height(56.dp)) { Text("Close") }
        }
    }
}

@Composable
private fun MountSettingsPanel(state: AppState) {
    var protocol by remember { mutableStateOf(state.mount.protocol) }
    var host by remember { mutableStateOf(state.mount.host) }
    var port by remember { mutableStateOf(state.mount.port.toString()) }
    var epoch by remember { mutableStateOf(state.mount.epoch) }
    var device by remember { mutableStateOf(state.mount.device.toString()) }
    var site by remember { mutableStateOf(state.site) }
    val settings = {
        MountSettings(protocol, host.trim(), port.toIntOrNull() ?: protocol.defaultPort, epoch, device.toIntOrNull() ?: 0)
    }
    // Another protocol starts from its own defaults, the saved one from the saved settings
    val choose = { option: MountProtocol ->
        val saved = if (option == state.mount.protocol) state.mount else MountSettings(option)
        protocol = option
        host = saved.host
        port = saved.port.toString()
        epoch = saved.epoch
        device = saved.device.toString()
    }

    Column(
        Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Mount", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MountProtocol.entries.forEach { option ->
                FilterChip(selected = protocol == option, onClick = { choose(option) }, label = { Text(option.label) })
            }
        }
        Text(protocol.hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(host, { host = it }, label = { Text("Address") }, singleLine = true, modifier = Modifier.weight(2f))
            OutlinedTextField(
                port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
            )
        }
        if (protocol == MountProtocol.ALPACA) {
            OutlinedTextField(
                device, { device = it.filter(Char::isDigit) }, label = { Text("Device number") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(if (protocol == MountProtocol.ALPACA) "Coordinates the mount expects, if it does not say" else "Coordinates the mount expects")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Epoch.entries.forEach { option ->
                FilterChip(
                    selected = epoch == option,
                    onClick = { epoch = option },
                    label = { Text(if (option == Epoch.DATE) "Of date (JNow)" else "J2000") },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { state.saveMount(settings()) }, modifier = Modifier.weight(1f)) { Text("Save") }
            OutlinedButton(
                onClick = { state.saveMount(settings()); state.test() },
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            ) { Text("Test the connection") }
        }
        if (state.status.isNotEmpty() && state.target == null) Text(state.status)

        CommandLog(state)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("DeepskyLog", fontWeight = FontWeight.Bold)
        OutlinedTextField(
            site, { site = it }, label = { Text("Address of DeepskyLog") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { state.saveSite(site) }, modifier = Modifier.fillMaxWidth()) { Text("Open this address") }
    }
}

/** The last lines that went to and came from the mount, newest last. */
@Composable
private fun CommandLog(state: AppState) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Command log", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = state::copyLog, enabled = state.log.isNotEmpty()) { Text("Copy") }
        TextButton(onClick = state::clearLog, enabled = state.log.isNotEmpty()) { Text("Clear") }
    }
    if (state.log.isEmpty()) {
        Text("Nothing sent to the mount yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            state.log.takeLast(LOG_LINES).forEach { entry ->
                Text(
                    MountLog.line(entry),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    color = if (entry.kind == MountLog.Kind.NOTE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private const val LOG_LINES = 100
