package be.deepskylog.telescope

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import be.deepskylog.telescope.mount.MountLog
import be.deepskylog.telescope.mount.MountSettings
import be.deepskylog.telescope.ui.AppScreen
import be.deepskylog.telescope.ui.AppState
import be.deepskylog.telescope.ui.NightTheme
import kotlinx.coroutines.launch

/**
 * DeepskyLog in a web view, starting on the lists to take to the telescope
 * (/observing-lists/eyepiece). The GoTo button of the page at the eyepiece
 * (a dslgoto://goto link) slews the mount at once; the same link from the
 * browser shows the object with a GoTo button. Logging in with Google or
 * GitHub runs in the browser (AppLogin).
 */
class MainActivity : ComponentActivity(), AppState {
    private lateinit var store: SettingsStore
    private lateinit var commands: MountCommands
    private lateinit var webView: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    override var target by mutableStateOf<GotoTarget?>(null)
        private set
    override var status by mutableStateOf("")
        private set
    override var busy by mutableStateOf(false)
        private set
    override var mount by mutableStateOf(MountSettings())
        private set
    override var site by mutableStateOf("")
        private set
    override var pageError by mutableStateOf("")
        private set
    override var log by mutableStateOf(emptyList<MountLog.Entry>())
        private set

    private val chooseFiles = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }

    // The mount command waiting for the local network permission
    private var afterPermission: (() -> Unit)? = null

    private val askLocalNetwork = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val command = afterPermission
        afterPermission = null
        if (granted) {
            command?.invoke()
        } else {
            status = "The app may not reach the mount: allow Nearby devices (local network) in the app's permissions."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = SettingsStore(this)
        commands = MountCommands(this)
        mount = store.load()
        site = store.site
        webView = createWebView()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else if (!handleLink(intent?.data)) {
            lists()
        }

        setContent {
            NightTheme {
                BackHandler(enabled = true) {
                    if (webView.canGoBack()) webView.goBack() else finish()
                }
                AppScreen(webView, this)
            }
        }
    }

    // launchMode singleTask: links from the browser (the next object, the end
    // of a login) reach this screen and close the Custom Tab above it
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent.data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    /** A dslgoto:// link from outside: an object to go to, or the end of a login. */
    private fun handleLink(uri: Uri?): Boolean {
        if (uri?.scheme != GotoTarget.SCHEME) return false
        when (uri.host) {
            "goto" -> GotoTarget.fromUri(uri)?.let {
                // From the browser: show it, the observer taps GoTo
                target = it
                status = ""
                if (webView.url == null) lists()
            }
            "login" -> {
                val code = uri.getQueryParameter("code")
                val verifier = store.loginVerifier
                store.loginVerifier = null
                if (code != null && verifier != null) {
                    webView.loadUrl(AppLogin.redeemUrl(site, code, verifier))
                } else {
                    Toast.makeText(this, "The login did not start in this app: try again.", Toast.LENGTH_LONG).show()
                }
            }
        }
        return true
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView = WebView(this).apply {
        setBackgroundColor(Color.BLACK)
        settings.javaScriptEnabled = true
        // The page at the eyepiece keeps observations noted offline in localStorage
        settings.domStorageEnabled = true
        // The page at the eyepiece leaves out its "the app did not open" hint
        settings.userAgentString = "${settings.userAgentString} DeepskyLogGoTo/${versionName()}"
        CookieManager.getInstance().setAcceptCookie(true)

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = navigate(request.url)

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                pageError = ""
            }

            // No connection, a wrong address: say so instead of a dark page
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) pageError = "Could not open ${request.url}: ${error.description}."
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && response.statusCode >= 400) {
                    pageError = "DeepskyLog at $site answered ${response.statusCode} for ${request.url.path}."
                }
            }
        }
        webChromeClient = object : WebChromeClient() {
            // The drawing of an observation
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    chooseFiles.launch(params.createIntent())
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }
        // The exports of a list (.skylist for the Nexus) go to Downloads
        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(url.toUri())
                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url))
                .addRequestHeader("User-Agent", userAgent)
                .setMimeType(mimeType)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            getSystemService(DownloadManager::class.java).enqueue(request)
            Toast.makeText(this@MainActivity, "Downloading $name", Toast.LENGTH_SHORT).show()
        }
    }

    /** Where a link of the page leads: true when the app takes it, false to load it in the web view. */
    private fun navigate(uri: Uri): Boolean {
        val siteUri = site.toUri()
        if (uri.scheme == GotoTarget.SCHEME) {
            if (uri.host == "goto") GotoTarget.fromUri(uri)?.let(::goTo)
            return true
        }
        AppLogin.providerOf(uri, siteUri)?.let { provider ->
            val verifier = AppLogin.newVerifier()
            store.loginVerifier = verifier
            CustomTabsIntent.Builder().build().launchUrl(this, AppLogin.startUrl(site, provider, verifier).toUri())
            return true
        }
        if ((uri.scheme == "http" || uri.scheme == "https") && uri.host == siteUri.host) return false

        // Other sites, mail, SkySafari, …
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app opens $uri", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun versionName(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "0"

    override fun lists() {
        webView.loadUrl("$site/observing-lists/eyepiece")
    }

    /**
     * Android 17 blocks connections to the local network (the Nexus at
     * 10.0.0.1) without the permission: the connection just times out.
     */
    private fun withLocalNetwork(command: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        ) {
            command()
        } else {
            afterPermission = command
            askLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    override fun goTo(target: GotoTarget) {
        this.target = target
        if (busy) return
        withLocalNetwork {
            busy = true
            status = "Slewing to ${target.name}…"
            lifecycleScope.launch {
                status = commands.goTo(mount, target)
                log = commands.log.entries()
                busy = false
            }
        }
    }

    override fun stop() = withLocalNetwork {
        lifecycleScope.launch {
            status = commands.stop(mount)
            log = commands.log.entries()
        }
    }

    override fun dismiss() {
        target = null
        status = ""
    }

    override fun test() = withLocalNetwork {
        busy = true
        status = "Connecting…"
        lifecycleScope.launch {
            status = commands.test(mount)
            log = commands.log.entries()
            busy = false
        }
    }

    override fun copyLog() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DeepskyLog GoTo log", commands.log.text()))
        Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show()
    }

    override fun clearLog() {
        commands.log.clear()
        log = emptyList()
    }

    override fun saveMount(settings: MountSettings) {
        mount = settings
        store.save(settings)
    }

    override fun saveSite(site: String) {
        store.site = site
        this.site = store.site
        lists()
    }
}
