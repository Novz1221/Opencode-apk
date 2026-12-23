package com.novz1221.opencodeapk

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.webkit.HttpAuthHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.novz1221.opencodeapk.Prefs.externalMode
import com.novz1221.opencodeapk.Prefs.externalPort
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.serverHost
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort
import com.novz1221.opencodeapk.Ui.compact
import com.novz1221.opencodeapk.Ui.dp
import com.novz1221.opencodeapk.Ui.miniButton
import com.novz1221.opencodeapk.Ui.row
import com.novz1221.opencodeapk.Ui.style
import java.util.concurrent.Executors
import org.json.JSONObject

/** Displays the real OpenCode WebUI served locally by bundled `opencode serve`. */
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
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var firstPageLoaded = false
    private var pageError = false
    private var destroyed = false
    private var lastLog = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        requestNotificationPermission()
        startRuntime()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = android.view.ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }

        val header = row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(dp(this@MainActivity, 8), dp(this@MainActivity, 4), dp(this@MainActivity, 6), dp(this@MainActivity, 4))
        }
        val title = TextView(this).style(12f, getColor(R.color.accent_strong), bold = true).apply {
            text = "OpenCode"
        }
        statusView = TextView(this).style(9f, getColor(R.color.muted), gravity = Gravity.END).apply {
            text = "● menyiapkan"
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                setMargins(dp(this@MainActivity, 4), 0, dp(this@MainActivity, 4), 0)
            }
            setOnClickListener { openSettings() }
        }
        header.addView(title)
        header.addView(statusView)
        header.addView(miniButton(this, "⋮").apply { setOnClickListener { showQuickMenu() } })
        header.addView(miniButton(this, "⚙").apply { setOnClickListener { openSettings() } })

        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        }

        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        configureWebView()

        loadingBox = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        loadingBox.addView(FluidLoadingView(this).apply {
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        })
        val loadingContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(this@MainActivity, 28), dp(this@MainActivity, 138), dp(this@MainActivity, 28), 0)
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        loadingContent.addView(TextView(this).style(20f, getColor(R.color.accent_strong), bold = true, Gravity.CENTER).apply {
            text = getString(R.string.loading_title)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 10) }
        })
        loadingDetail = TextView(this).style(13f, getColor(R.color.muted), gravity = Gravity.CENTER).apply {
            text = "Menyiapkan runtime OpenCode…"
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 24) }
        }
        loadingContent.addView(loadingDetail)
        loadingContent.addView(compact(this, "Pengaturan").apply { setOnClickListener { openSettings() } })
        loadingBox.addView(loadingContent)

        setupBox = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val setupInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 22), dp(this@MainActivity, 28), dp(this@MainActivity, 22), dp(this@MainActivity, 28))
        }
        setupTitle = TextView(this).style(19f, getColor(R.color.accent_strong), bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 12) }
        }
        setupBody = TextView(this).style(13.5f, getColor(R.color.accent)).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 20) }
        }
        val setupRow = row(this)
        setupRow.addView(compact(this, "Pengaturan").apply { setOnClickListener { openSettings() } })
        setupRow.addView(compact(this, "Coba Lagi").apply { setOnClickListener { startRuntime() } })
        setupInner.addView(setupTitle)
        setupInner.addView(setupBody)
        setupInner.addView(setupRow)
        setupBox.addView(setupInner)

        content.addView(web)
        content.addView(loadingBox)
        content.addView(setupBox)
        root.addView(header)
        root.addView(content)
        setContentView(root)
    }

    private fun openSettings() {
        startActivityForResult(Intent(this, SettingsActivity::class.java), REQ_SETTINGS)
    }

    fun requestScreenCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_SCREEN)
    }

    private fun showQuickMenu() {
        val items = arrayOf(
            "⌨  Tampilkan / sembunyikan keyboard",
            "📋  Tempel dari clipboard",
            "🖥  Tangkap layar realtime",
            "🐚  Terminal / Pkg install",
            "🎤  Mic mengambang (di luar app)",
            "↻  Mulai ulang OpenCode",
            "⚙  Pengaturan"
        )
        AlertDialog.Builder(this)
            .setTitle("Aksi OpenCode")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> toggleKeyboard()
                    1 -> pasteFromClipboard()
                    2 -> requestScreenCapture()
                    3 -> startActivity(Intent(this, TerminalActivity::class.java))
                    4 -> {
                        if (android.provider.Settings.canDrawOverlays(this) &&
                            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        ) {
                            ContextCompat.startForegroundService(this, Intent(this, FloatingMicService::class.java))
                            Toast.makeText(this, "Mic mengambang aktif 🎤", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "Aktifkan izin Overlay + Mic di ⚙", Toast.LENGTH_SHORT).show()
                            openSettings()
                        }
                    }
                    5 -> startRuntime()
                    6 -> openSettings()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    /** Injects Basic auth into WebUI fetch/XHR so no Pair/Connect prompt is needed. */
    private fun injectAuthShim() {
        val pass = serverPassword.ifBlank { RuntimeManager.FIXED_PASSWORD }
        val auth = android.util.Base64.encodeToString(
            "opencode:$pass".toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        val port = serverPort
        val js = """
(function(){
  var AUTH = 'Basic $auth';
  var PORT = '$port';
  function local(u){ var s=String(u||''); return s.indexOf('/')===0 || s.indexOf('127.0.0.1:'+PORT)!==-1; }
  var of = window.fetch;
  if (of && !window.__ocAuthPatched) {
    window.fetch = function(input, init){
      if (local(typeof input==='string'?input:(input&&input.url))) {
        init = init || {};
        var h = new Headers(init.headers || (input && input.headers));
        h.set('Authorization', AUTH);
        init.headers = h;
      }
      return of.call(this, input, init);
    };
    var oo = XMLHttpRequest.prototype.open;
    var os = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(m,u){
      if (local(u)) return oo.call(this, m, u, arguments.length>2?arguments[2]:true);
      return oo.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function(b){
      try { this.setRequestHeader('Authorization', AUTH); } catch(e){}
      return os.call(this, b);
    };
    window.__ocAuthPatched = true;
  }
})();
""".trimIndent()
        web.evaluateJavascript(js, null)
    }

    private fun toggleKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        web.requestFocus()
        if (imm.isAcceptingText) {
            imm.hideSoftInputFromWindow(web.windowToken, 0)
        } else {
            imm.showSoftInput(web, InputMethodManager.SHOW_FORCED)
        }
    }

    /** Reads clipboard and dispatches input events so WebUI detects pasted text. */
    private fun pasteFromClipboard() {
        val text = try {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (text.isBlank()) {
            Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show()
            return
        }
        web.requestFocus()
        val quoted = JSONObject.quote(text)
        val js = """
(function(){
  var el = document.activeElement;
  if (!el || !('value' in el)) {
    var ta = document.querySelector('textarea, input[type=text], [contenteditable=true]');
    if (ta) ta.focus();
    el = document.activeElement;
  }
  if (!el || !('value' in el)) return 'no-input';
  var s = $quoted;
  try {
    if (typeof el.setRangeText === 'function') {
      el.setRangeText(s, el.selectionStart == null ? el.value.length : el.selectionStart,
                      el.selectionEnd == null ? el.value.length : el.selectionEnd, 'end');
    } else {
      el.value = (el.value || '') + s;
    }
  } catch(e) { el.value = (el.value || '') + s; }
  el.dispatchEvent(new Event('input', {bubbles:true}));
  el.dispatchEvent(new Event('change', {bubbles:true}));
  return 'ok';
})()
""".trimIndent()
        web.evaluateJavascript(js) { result ->
            val ok = result?.contains("ok") == true
            Toast.makeText(this, if (ok) "Tertempel" else "Ketuk kolom chat dulu, lalu 📋", Toast.LENGTH_SHORT).show()
            if (ok) {
                val imm = getSystemService(InputMethodManager::class.java)
                imm.showSoftInput(web, InputMethodManager.SHOW_FORCED)
            }
        }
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
                if (!firstPageLoaded && !pageError) {
                    firstPageLoaded = true
                    injectAuthShim()
                    hideLoading()
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true && !destroyed) {
                    pageError = true
                    showSetup(
                        "Gagal memuat WebUI",
                        "Tidak dapat membuka ${Prefs.baseUrl(this@MainActivity)}.\n\n${error?.description ?: "Server tidak merespons"}\n\n" +
                            "Coba tekan Coba Lagi atau periksa pengaturan."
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
        if (requestCode == REQ_SCREEN && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenControlService::class.java).apply {
                putExtra("result_code", resultCode)
                putExtra("data", data)
            }
            ContextCompat.startForegroundService(this, i)
            Toast.makeText(this, "Tangkap layar aktif (127.0.0.1:4101/latest.jpg)", Toast.LENGTH_SHORT).show()
            return
        }
        if (requestCode == REQ_SETTINGS && resultCode == RESULT_OK) {
            RuntimeManager.stopServer()
            startRuntime()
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
            hide?.animate()?.cancel(); hide?.visibility = View.GONE
            show?.animate()?.cancel(); show?.visibility = View.VISIBLE
            return
        }
        hide?.let { v ->
            if (v.visibility == View.VISIBLE) {
                v.animate().cancel()
                v.animate().alpha(0f).setDuration(180).setInterpolator(DecelerateInterpolator())
                    .withEndAction { v.visibility = View.GONE; v.alpha = 1f }.start()
            }
        }
        show?.let { v ->
            v.animate().cancel()
            if (v.visibility != View.VISIBLE) {
                v.alpha = 0f
                v.visibility = View.VISIBLE
            }
            v.animate().alpha(1f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun showLoading(detail: String) {
        loadingDetail.text = detail
        animateSwap(show = loadingBox, hide = setupBox)
        statusView.text = "● menyiapkan"
        statusView.setTextColor(getColor(R.color.warn))
    }

    private fun hideLoading() {
        animateSwap(show = web, hide = loadingBox)
        statusView.text = "● aktif"
        statusView.setTextColor(getColor(R.color.ok))
    }

    private fun showSetup(title: String, body: String) {
        setupTitle.text = title
        setupBody.text = body
        animateSwap(show = setupBox, hide = loadingBox)
        statusView.text = "● perlu perhatian"
        statusView.setTextColor(getColor(R.color.error))
    }

    private fun startRuntime() {
        if (destroyed) return
        firstPageLoaded = false
        pageError = false
        lastLog = ""
        if (externalMode) {
            if (serverPassword.isBlank()) {
                showSetup(
                    "Connect ke Termux",
                    "Buka ⚙ → aktifkan Mode Termux dan isi password dari perintah `opencode serve` di Termux.\n\n" +
                        "Di Termux jalankan:\nopencode serve --hostname 127.0.0.1 --port ${externalPort}\n" +
                        "lalu salin baris `server password …` ke ⚙."
                )
                return
            }
            showLoading("Menghubungkan ke server Termux…")
            waitForServer()
            return
        }
        showLoading("Menyiapkan runtime OpenCode…")
        ioExecutor.execute {
            try {
                RuntimeManager.prepare(this) { msg ->
                    runOnUiThread { if (!destroyed) loadingDetail.text = msg }
                }
                RuntimeManager.applySettings(this)
                val pass = RuntimeManager.startServer(this) { line -> lastLog = line }
                runOnUiThread {
                    if (destroyed) return@runOnUiThread
                    if (pass.isNullOrBlank()) {
                        showSetup(
                            "OpenCode belum bisa dimulai",
                            "Runtime gagal menghasilkan kata sandi server.\n\n${lastLog.take(500)}\n\n" +
                                "Coba tekan Coba Lagi atau buka ⚙ untuk mengatur Connect / API key."
                        )
                    } else {
                        serverPassword = pass
                        showLoading("Server siap, memuat WebUI OpenCode…")
                        waitForServer()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (destroyed) return@runOnUiThread
                    showSetup("Gagal menyiapkan runtime", "${e.message}\n\nCoba tekan Coba Lagi.")
                }
            }
        }
    }

    private fun waitForServer(attempt: Int = 0) {
        if (destroyed) return
        ioExecutor.execute {
            val online = runCatching { OcNative.isServerOnline(this) }.getOrDefault(false)
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                if (online) loadWebUi()
                else if (attempt < 25) mainHandler.postDelayed({ waitForServer(attempt + 1) }, 400)
                else showSetup(
                    "Server belum bisa dihubungi",
                    "${Prefs.baseUrl(this@MainActivity)}/api/info belum merespons.\n\n${lastLog.take(400)}"
                )
            }
        }
    }

    private fun loadWebUi() {
        if (destroyed) return
        firstPageLoaded = false
        pageError = false
        showLoading("Memuat antarmuka Web OpenCode…")
        web.setHttpAuthUsernamePassword(serverHost, "Secure Area", "opencode", serverPassword)
        web.setHttpAuthUsernamePassword(serverHost, "", "opencode", serverPassword)
        maybeStartMonitor()
        // Keep the URL free of credentials: the WebUI uses fetch() with relative URLs,
        // which Chromium rejects if location.href contains user:password@.
        web.loadUrl("http://${serverHost}:${serverPort}/")
        mainHandler.postDelayed({
            if (!destroyed && !firstPageLoaded) {
                showSetup(
                    "WebUI belum termuat",
                    "Server aktif tetapi halaman OpenCode belum selesai dimuat. Periksa koneksi ke " +
                        "${Prefs.baseUrl(this@MainActivity)} lalu tekan Coba Lagi."
                )
            }
        }, 15_000)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQ_FILE = 7001
        private const val REQ_NOTIF = 7002
        private const val REQ_SETTINGS = 7003
        private const val REQ_SCREEN = 7004
    }
}
