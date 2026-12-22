package com.novz1221.opencodeapk

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.animation.FastOutSlowInInterpolator
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.novz1221.opencodeapk.Prefs.autoStart
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.serverHost
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort
import com.novz1221.opencodeapk.Ui.style
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var loadingBox: FrameLayout
    private lateinit var loadingDetail: TextView
    private lateinit var setupBox: ScrollView
    private lateinit var setupTitle: TextView
    private lateinit var setupBody: TextView
    private lateinit var statusView: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var receiver: BroadcastReceiver? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var destroyed = false
    private var lastError = ""
    private var firstPageLoaded = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        registerResultReceiver()
        requestNotificationPermission()
        startFlow()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val header = Ui.row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val title = TextView(this).style(17f, getColor(R.color.accent_strong), bold = true).apply {
            text = "OpenCode"
        }
        statusView = TextView(this).style(11f, getColor(R.color.muted), gravity = Gravity.END).apply {
            text = "● menyiapkan"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8), 0)
        }
        val refreshBtn = Ui.compact(this, "↻").apply { setOnClickListener { startFlow(forceRestart = true) } }
        val settingsBtn = Ui.compact(this, "⚙").apply {
            setOnClickListener { startActivityForResult(Intent(this@MainActivity, SettingsActivity::class.java), REQ_SETTINGS) }
        }
        header.addView(title)
        header.addView(statusView)
        header.addView(refreshBtn)
        header.addView(settingsBtn)

        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        configureWebView()

        loadingBox = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        loadingBox.addView(FluidLoadingView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        })
        val loadingContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@MainActivity, 28), Ui.dp(this@MainActivity, 138), Ui.dp(this@MainActivity, 28), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val loadingTitle = TextView(this).style(20f, getColor(R.color.accent_strong), bold = true, Gravity.CENTER).apply {
            text = getString(R.string.loading_title)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 10) }
        }
        loadingDetail = TextView(this).style(13f, getColor(R.color.muted), gravity = Gravity.CENTER).apply {
            text = "Menyiapkan Termux…"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 24) }
        }
        val loadingSettings = Ui.compact(this, "Pengaturan").apply {
            setOnClickListener { startActivityForResult(Intent(this@MainActivity, SettingsActivity::class.java), REQ_SETTINGS) }
        }
        loadingContent.addView(loadingTitle)
        loadingContent.addView(loadingDetail)
        loadingContent.addView(loadingSettings)
        loadingBox.addView(loadingContent)

        setupBox = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }
        val setupInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 28), Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 28))
        }
        setupTitle = TextView(this).style(19f, getColor(R.color.accent_strong), bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 12) }
        }
        setupBody = TextView(this).style(13.5f, getColor(R.color.accent)).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@MainActivity, 20) }
        }
        val buttonsRow1 = Ui.row(this)
        val permBtn = Ui.compact(this, "Buka Izin").apply {
            setOnClickListener { TermuxBridge.openAppPermissions(this@MainActivity) }
        }
        val termuxBtn = Ui.compact(this, "Buka Termux").apply {
            setOnClickListener { TermuxBridge.openTermux(this@MainActivity) }
        }
        buttonsRow1.addView(permBtn)
        buttonsRow1.addView(termuxBtn)
        val buttonsRow2 = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(this@MainActivity, 8) }
        }
        val copyBtn = Ui.compact(this, "Salin Perintah").apply {
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Termux setup", TermuxBridge.SETUP_COMMAND))
                Toast.makeText(this@MainActivity, "Perintah disalin", Toast.LENGTH_SHORT).show()
            }
        }
        val setupSettingsBtn = Ui.compact(this, "Pengaturan").apply {
            setOnClickListener { startActivityForResult(Intent(this@MainActivity, SettingsActivity::class.java), REQ_SETTINGS) }
        }
        val retryBtn = Ui.compact(this, "Coba Lagi").apply {
            setOnClickListener { startFlow(forceRestart = true) }
        }
        buttonsRow2.addView(copyBtn)
        buttonsRow2.addView(setupSettingsBtn)
        buttonsRow2.addView(retryBtn)

        setupInner.addView(setupTitle)
        setupInner.addView(setupBody)
        setupInner.addView(buttonsRow1)
        setupInner.addView(buttonsRow2)
        setupBox.addView(setupInner)

        content.addView(web)
        content.addView(loadingBox)
        content.addView(setupBox)
        root.addView(header)
        root.addView(content)
        setContentView(root)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                if (uri.host == serverHost) return false
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onReceivedHttpAuthRequest(view: WebView?, handler: HttpAuthHandler?, host: String?, realm: String?) {
                val pass = serverPassword
                if (handler != null && pass.isNotBlank()) handler.proceed("opencode", pass)
                else handler?.cancel()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (!firstPageLoaded) {
                    firstPageLoaded = true
                    showWeb()
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true && !destroyed) {
                    showSetup(
                        "Gagal memuat WebUI",
                        "Tidak dapat membuka ${Prefs.baseUrl(this@MainActivity)}.\n\n${error?.description ?: "Server tidak merespons"}\n\nPastikan server OpenCode masih berjalan, lalu tekan Coba Lagi."
                    )
                }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val picker = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                startActivityForResult(Intent.createChooser(picker, "Pilih berkas"), REQ_FILE)
                return true
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETTINGS && resultCode == RESULT_OK) {
            startFlow(forceRestart = true)
            return
        }
        if (requestCode == REQ_FILE) {
            val cb = fileCallback ?: return
            fileCallback = null
            val uris = mutableListOf<Uri>()
            if (resultCode == RESULT_OK && data != null) {
                val clip = data.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
                } else {
                    data.data?.let { uris.add(it) }
                }
            }
            cb.onReceiveValue(uris.toTypedArray())
        }
    }

    private fun registerResultReceiver() {
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == TermuxBridge.ACTION_RESULT) handleTermuxResult(intent)
            }
        }
        val filter = IntentFilter(TermuxBridge.ACTION_RESULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            maybeStartMonitor()
        }
    }

    private fun maybeStartMonitor() {
        if (notificationsEnabled && Notifications.hasPermission(this) && serverPassword.isNotBlank()) {
            ContextCompat.startForegroundService(this, Intent(this, TaskMonitorService::class.java))
        }
    }

    private fun animateSwap(show: View?, hide: View?) {
        val scale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } else 1f
        if (scale == 0f) {
            hide?.animate()?.cancel()
            hide?.visibility = View.GONE
            show?.animate()?.cancel()
            show?.alpha = 1f
            show?.scaleX = 1f
            show?.scaleY = 1f
            show?.visibility = View.VISIBLE
            return
        }
        hide?.let { v ->
            if (v.visibility == View.VISIBLE) {
                v.animate().cancel()
                v.animate().alpha(0f).setDuration(170)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .withEndAction { v.visibility = View.GONE; v.alpha = 1f }
                    .start()
            }
        }
        show?.let { v ->
            v.animate().cancel()
            if (v.visibility != View.VISIBLE) {
                v.alpha = 0f
                v.scaleX = 0.96f
                v.scaleY = 0.96f
                v.visibility = View.VISIBLE
            }
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(280)
                .setInterpolator(FastOutSlowInInterpolator()).start()
        }
    }

    private fun checkServerAsync(onResult: (Boolean) -> Unit) {
        ioExecutor.execute {
            val online = runCatching { OcNative.isServerOnline(this) }.getOrDefault(false)
            runOnUiThread {
                if (!destroyed) onResult(online)
            }
        }
    }

    private fun showLoading(detail: String) {
        loadingDetail.text = detail
        animateSwap(show = loadingBox, hide = setupBox)
        statusView.text = "● menyiapkan"
        statusView.setTextColor(getColor(R.color.warn))
    }

    private fun showSetup(title: String, body: String) {
        setupTitle.text = title
        setupBody.text = body
        animateSwap(show = setupBox, hide = loadingBox)
        statusView.text = "● perlu setup"
        statusView.setTextColor(getColor(R.color.error))
    }

    private fun showWeb() {
        animateSwap(show = web, hide = loadingBox)
        setupBox.visibility = View.GONE
        statusView.text = "● aktif"
        statusView.setTextColor(getColor(R.color.ok))
    }

    private fun startFlow(forceRestart: Boolean = false) {
        if (destroyed) return
        firstPageLoaded = false
        lastError = ""
        if (!TermuxBridge.isTermuxInstalled(this)) {
            showSetup(
                "Termux belum terpasang",
                "OpenCode APK membutuhkan Termux dan opencode v2.\n\n" +
                    "1. Pasang Termux dari F-Droid (com.termux)\n" +
                    "2. Di Termux jalankan: curl -fsSL https://opencode.ai/v2/install | bash\n" +
                    "3. Kembali ke aplikasi ini lalu tekan Coba Lagi."
            )
            return
        }
        if (!TermuxBridge.hasRunCommandPermission(this)) {
            showSetup("Izin Termux belum aktif", setupInstructions())
            return
        }
        if (!forceRestart && !autoStart && serverPassword.isNotBlank()) {
            showLoading("Menghubungkan ke server yang sudah berjalan…")
            waitForServer()
            return
        }
        if (!forceRestart && serverPassword.isNotBlank()) {
            showLoading("Mengecek server OpenCode…")
            checkServerAsync { online ->
                if (online) loadWebUi() else launchServer()
            }
        } else {
            launchServer()
        }
    }

    private fun launchServer() {
        showLoading("Menjalankan opencode serve di Termux…")
        TermuxBridge.sendScript(
            this,
            TermuxBridge.bootstrapScript(serverPort),
            TermuxBridge.REQ_START_SERVER,
            "OpenCode APK: jalankan server"
        )
        mainHandler.postDelayed({
            if (!destroyed && loadingBox.visibility == View.VISIBLE) {
                showSetup(
                    "Server belum merespons",
                    "Perintah ke Termux belum selesai dalam 25 detik.\n\n" + setupInstructions() +
                        if (lastError.isBlank()) "" else "\nDetail terakhir:\n${lastError.take(400)}"
                )
            }
        }, 25_000)
    }

    private fun handleTermuxResult(intent: Intent) {
        if (destroyed) return
        val requestId = intent.getStringExtra(TermuxBridge.EXTRA_REQUEST_ID).orEmpty()
        if (requestId != TermuxBridge.REQ_START_SERVER) return
        val stdout = intent.getStringExtra(TermuxBridge.EXTRA_STDOUT).orEmpty()
        val stderr = intent.getStringExtra(TermuxBridge.EXTRA_STDERR).orEmpty()
        val errmsg = intent.getStringExtra(TermuxBridge.EXTRA_ERRMSG).orEmpty()
        val exitCode = intent.getIntExtra(TermuxBridge.EXTRA_EXIT_CODE, -1)
        val errCode = intent.getIntExtra(TermuxBridge.EXTRA_ERR_CODE, -1)

        val password = OcNative.extractPassword(stdout)
        if (password.isBlank()) {
            lastError = listOf(stdout, stderr, errmsg).filter { it.isNotBlank() }.joinToString("\n").take(400)
            showSetup(
                "Gagal menjalankan server OpenCode",
                "exit=$exitCode err=$errCode\n\n${lastError.ifBlank { "Tidak ada output dari Termux." }}\n\n" + setupInstructions()
            )
            return
        }
        serverPassword = password
        showLoading("Server siap, memuat antarmuka Web…")
        waitForServer()
    }

    private fun waitForServer(attempt: Int = 0) {
        if (destroyed) return
        checkServerAsync { online ->
            if (online) loadWebUi()
            else if (attempt < 25) {
                mainHandler.postDelayed({ waitForServer(attempt + 1) }, 400)
            } else {
                showSetup(
                    "Server belum bisa dihubungi",
                    "Password server sudah diterima tetapi ${Prefs.baseUrl(this@MainActivity)}/api/info belum merespons.\n\n" +
                        "Coba buka Termux dan jalankan: opencode serve --hostname 127.0.0.1 --port ${serverPort}\n\n" +
                        "Kemudian tekan Coba Lagi."
                )
            }
        }
    }

    private fun loadWebUi() {
        if (destroyed) return
        firstPageLoaded = false
        showLoading("Memuat antarmuka Web OpenCode…")
        web.setHttpAuthUsernamePassword(serverHost, "Secure Area", "opencode", serverPassword)
        maybeStartMonitor()
        web.loadUrl("http://${serverHost}:${serverPort}/")
        mainHandler.postDelayed({
            if (!destroyed && !firstPageLoaded) {
                showSetup(
                    "WebUI belum termuat",
                    "Server aktif tetapi halaman WebUI belum selesai dimuat. Periksa koneksi ke ${Prefs.baseUrl(this@MainActivity)} lalu tekan Coba Lagi."
                )
            }
        }, 15_000)
    }

    private fun setupInstructions(): String =
        "1. Pasang & buka Termux, lalu pastikan opencode v2 terpasang (opencode --version).\n" +
        "2. Pengaturan Android → Aplikasi → OpenCode APK → Izin → aktifkan " +
        "\"Run commands in Termux environment\".\n" +
        "3. Di Termux jalankan:\n   " + TermuxBridge.SETUP_COMMAND + "\n" +
        "4. (Disarankan) Beri izin \"Draw over other apps\" ke Termux.\n" +
        "5. Kembali ke aplikasi ini lalu tekan Coba Lagi."

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        receiver?.let { unregisterReceiver(it) }
        receiver = null
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQ_FILE = 7001
        private const val REQ_NOTIF = 7002
        private const val REQ_SETTINGS = 7003
    }
}
