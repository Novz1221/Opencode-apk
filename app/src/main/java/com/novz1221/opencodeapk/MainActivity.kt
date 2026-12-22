package com.novz1221.opencodeapk

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.novz1221.opencodeapk.Prefs.autoStart
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.onboardingDone
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort
import com.novz1221.opencodeapk.Ui.style
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Native OpenCode chat UI styled after the WebUI, backed by the Rust HTTP bridge. */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var chatPane: LinearLayout
    private lateinit var sidebar: LinearLayout
    private lateinit var scrim: View
    private lateinit var sessionListContainer: LinearLayout
    private lateinit var sessionTitleView: TextView
    private lateinit var modelChip: TextView
    private lateinit var statusView: TextView
    private lateinit var chatScroll: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var inputEdit: EditText
    private lateinit var typingRow: LinearLayout
    private lateinit var loadingBox: FrameLayout
    private lateinit var loadingDetail: TextView
    private lateinit var setupBox: ScrollView
    private lateinit var setupTitle: TextView
    private lateinit var setupBody: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val sessions = mutableListOf<SessionItem>()
    private var currentSessionId: String? = null
    private var renderedSignature = ""
    private var isSending = false
    private var destroyed = false
    private var drawerOpen = false
    private var tabletMode = false
    private var lastError = ""
    private var lastLog = ""

    companion object {
        const val EXTRA_START_NOW = "start_now"
        private const val REQ_NOTIF = 7002
        private const val REQ_SETTINGS = 7003
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!onboardingDone) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        buildUi()
        requestNotificationPermission()
        startRuntime()
    }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }

        chatPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }

        val topBar = Ui.row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 10))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        topBar.addView(Ui.compact(this, "☰").apply { setOnClickListener { toggleDrawer() } })
        sessionTitleView = TextView(this).style(15f, getColor(R.color.accent_strong), bold = true).apply {
            text = "OpenCode"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                setMargins(Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8), 0)
            }
        }
        modelChip = TextView(this).style(11f, getColor(R.color.ok)).apply {
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 5), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 5))
            setOnClickListener { openSettings() }
        }
        statusView = TextView(this).style(10f, getColor(R.color.muted)).apply {
            text = "● menyiapkan"
            setPadding(Ui.dp(this@MainActivity, 6), 0, Ui.dp(this@MainActivity, 4), 0)
        }
        topBar.addView(sessionTitleView)
        topBar.addView(modelChip)
        topBar.addView(statusView)
        topBar.addView(Ui.compact(this, "↻").apply { setOnClickListener { refreshSessions(); loadCurrentMessages() } })
        topBar.addView(Ui.compact(this, "⚙").apply { setOnClickListener { openSettings() } })

        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 24))
        }
        chatScroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            addView(chatContainer, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        typingRow = Ui.row(this).apply {
            setPadding(Ui.dp(this@MainActivity, 14), 0, Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8))
            visibility = View.GONE
            addView(TextView(this@MainActivity).style(12f, getColor(R.color.ok)).apply {
                text = "● OpenCode sedang bekerja…"
            })
        }

        val inputBar = Ui.row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 10))
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }
        inputEdit = EditText(this).apply {
            hint = "Tanya OpenCode…"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND ||
                    (event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)
                ) {
                    sendPrompt()
                    true
                } else false
            }
        }
        val sendBtn = Ui.compact(this, "↑ Kirim").apply {
            setTextColor(getColor(R.color.bg))
            setBackgroundColor(getColor(R.color.ok))
            setOnClickListener { sendPrompt() }
        }
        inputBar.addView(inputEdit)
        inputBar.addView(sendBtn)

        chatPane.addView(topBar)
        chatPane.addView(chatScroll)
        chatPane.addView(typingRow)
        chatPane.addView(inputBar)
        root.addView(chatPane)

        scrim = View(this).apply {
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            visibility = View.GONE
            setOnClickListener { closeDrawer() }
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        root.addView(scrim)

        sidebar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.surface))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                Ui.dp(this@MainActivity, 250),
                MATCH_PARENT,
                Gravity.START
            )
        }
        val sideHeader = Ui.row(this).apply {
            setPadding(Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 14), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 12))
            addView(TextView(this@MainActivity).style(16f, getColor(R.color.accent_strong), bold = true).apply { text = "OpenCode" })
            addView(View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })
            addView(Ui.compact(this@MainActivity, "✕").apply { setOnClickListener { closeDrawer() } })
        }
        val newSessionBtn = Button(this).apply {
            text = "＋  Sesi Baru"
            setTextColor(getColor(R.color.bg))
            setBackgroundColor(getColor(R.color.ok))
            val p = Ui.dp(this@MainActivity, 12)
            setPadding(p, Ui.dp(this@MainActivity, 10), p, Ui.dp(this@MainActivity, 10))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(Ui.dp(this@MainActivity, 12), 0, Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10))
            }
            setOnClickListener { newSession() }
        }
        sessionListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val sessionScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            addView(sessionListContainer, ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val sideFooter = Ui.row(this).apply {
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 10))
            addView(Ui.compact(this@MainActivity, "⚙ Pengaturan").apply { setOnClickListener { openSettings() } })
            addView(Ui.compact(this@MainActivity, "Model").apply { setOnClickListener { openSettings() } })
        }
        sidebar.addView(sideHeader)
        sidebar.addView(newSessionBtn)
        sidebar.addView(sessionScroll)
        sidebar.addView(sideFooter)
        root.addView(sidebar)

        loadingBox = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        loadingBox.addView(FluidLoadingView(this).apply {
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        })
        val loadingContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@MainActivity, 28), Ui.dp(this@MainActivity, 138), Ui.dp(this@MainActivity, 28), 0)
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val loadingTitle = TextView(this).style(20f, getColor(R.color.accent_strong), bold = true, Gravity.CENTER).apply {
            text = getString(R.string.loading_title)
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = Ui.dp(this@MainActivity, 10) }
        }
        loadingDetail = TextView(this).style(13f, getColor(R.color.muted), gravity = Gravity.CENTER).apply {
            text = "Menyiapkan Termux…"
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = Ui.dp(this@MainActivity, 24) }
        }
        loadingContent.addView(loadingTitle)
        loadingContent.addView(loadingDetail)
        loadingContent.addView(Ui.compact(this, "Pengaturan").apply { setOnClickListener { openSettings() } })
        loadingBox.addView(loadingContent)
        root.addView(loadingBox)

        setupBox = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val setupInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 28), Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 28))
        }
        setupTitle = TextView(this).style(19f, getColor(R.color.accent_strong), bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = Ui.dp(this@MainActivity, 12) }
        }
        setupBody = TextView(this).style(13.5f, getColor(R.color.accent)).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = Ui.dp(this@MainActivity, 20) }
        }
        val row = Ui.row(this)
        row.addView(Ui.compact(this, "Pengaturan").apply { setOnClickListener { openSettings() } })
        row.addView(Ui.compact(this, "Coba Lagi").apply { setOnClickListener { startRuntime() } })
        setupInner.addView(setupTitle)
        setupInner.addView(setupBody)
        setupInner.addView(row)
        setupBox.addView(setupInner)
        root.addView(setupBox)

        setContentView(root)
        updateModelChip()
        if (resources.displayMetrics.widthPixels >= Ui.dp(this, 620)) {
            tabletMode = true
            sidebar.visibility = View.VISIBLE
        }
    }

    private fun openSettings() {
        startActivityForResult(Intent(this, SettingsActivity::class.java), REQ_SETTINGS)
    }

    private fun toggleDrawer() {
        if (tabletMode) {
            sidebar.visibility = if (sidebar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            return
        }
        if (drawerOpen) closeDrawer() else {
            drawerOpen = true
            sidebar.visibility = View.VISIBLE
            scrim.visibility = View.VISIBLE
            sidebar.alpha = 0f
            sidebar.animate().alpha(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
            scrim.animate().alpha(1f).setDuration(200).start()
        }
    }

    private fun closeDrawer() {
        if (tabletMode || !drawerOpen) return
        drawerOpen = false
        sidebar.animate().alpha(0f).setDuration(160).withEndAction { sidebar.visibility = View.GONE }.start()
        scrim.animate().alpha(0f).setDuration(160).withEndAction { scrim.visibility = View.GONE }.start()
    }

    private fun updateModelChip() {
        val model = Prefs.effectiveModel(this)
        val label = model?.substringAfterLast('/') ?: "default"
        val mode = Prefs.preset(this).label
        modelChip.text = "$mode · $label"
    }

    private fun renderSessionList() {
        sessionListContainer.removeAllViews()
        sessions.forEach { item ->
            sessionListContainer.addView(sessionItemView(item, item.id == currentSessionId))
        }
    }

    private fun sessionItemView(item: SessionItem, selected: Boolean): View {
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (selected) getColor(R.color.surface_alt) else Color.TRANSPARENT)
            setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9), Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 9))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = Ui.dp(this@MainActivity, 3) }
            setOnClickListener { selectSession(item) }
            setOnLongClickListener { confirmDelete(item); true }
        }
        view.addView(TextView(this).style(13f, if (selected) getColor(R.color.accent_strong) else getColor(R.color.accent), bold = selected).apply {
            text = item.title
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        view.addView(TextView(this).style(10.5f, getColor(R.color.muted)).apply {
            text = relativeTime(item.updated)
        })
        return view
    }

    private fun relativeTime(ts: Long): String {
        if (ts <= 0) return ""
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < 60_000 -> "baru saja"
            diff < 3_600_000 -> "${diff / 60_000} mnt lalu"
            diff < 86_400_000 -> "${diff / 3_600_000} jam lalu"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ts))
        }
    }

    private fun renderMessages(list: List<ChatMessage>) {
        val signature = list.joinToString("\u0001") { it.role + ":" + it.text }
        if (signature == renderedSignature) return
        renderedSignature = signature
        chatContainer.removeAllViews()
        if (list.isEmpty()) {
            chatContainer.addView(TextView(this).style(13.5f, getColor(R.color.muted), gravity = Gravity.CENTER).apply {
                text = "Ketik pesan untuk mulai bicara dengan OpenCode.\nPilih Connect Mode di ⚙ untuk mengatur model & koneksi."
                setPadding(Ui.dp(this@MainActivity, 12), Ui.dp(this@MainActivity, 48), Ui.dp(this@MainActivity, 12), 0)
            })
            return
        }
        val maxWidth = minOf(Ui.dp(this, 340), (resources.displayMetrics.widthPixels * 0.86f).toInt())
        list.forEach { msg ->
            val isUser = msg.role == "user"
            val tv = TextView(this).style(13.5f, getColor(R.color.accent)).apply {
                text = msg.text
                setTextIsSelectable(true)
                setLineSpacing(Ui.dp(this@MainActivity, 3).toFloat(), 1f)
                background = getDrawable(if (isUser) R.drawable.bubble_user else R.drawable.bubble_assistant)
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (isUser) Gravity.END else Gravity.START
            }
            row.addView(tv, LinearLayout.LayoutParams(maxWidth, WRAP_CONTENT).apply {
                bottomMargin = Ui.dp(this@MainActivity, 10)
            })
            chatContainer.addView(row)
        }
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun selectSession(item: SessionItem) {
        currentSessionId = item.id
        sessionTitleView.text = item.title
        renderedSignature = ""
        renderSessionList()
        closeDrawer()
        loadCurrentMessages()
    }

    private fun loadCurrentMessages() {
        val sid = currentSessionId ?: return
        ioExecutor.execute {
            val msgs = runCatching { OpenCodeClient.messages(this, sid) }.getOrDefault(emptyList())
            val active = runCatching { OcNative.activeSessions(this) }.getOrDefault(emptySet())
            runOnUiThread {
                if (destroyed || currentSessionId != sid) return@runOnUiThread
                renderMessages(msgs)
                typingRow.visibility = if (sid in active) View.VISIBLE else View.GONE
            }
        }
    }

    private fun newSession() {
        showLoading("Membuat sesi baru…")
        ioExecutor.execute {
            runCatching { OpenCodeClient.createSession(this) }
                .onSuccess { item ->
                    runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        sessions.add(0, item)
                        currentSessionId = item.id
                        sessionTitleView.text = "Sesi baru"
                        renderedSignature = ""
                        renderSessionList()
                        renderMessages(emptyList())
                        closeDrawer()
                        hideLoading()
                    }
                }
                .onFailure { err ->
                    runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        hideLoading()
                        Toast.makeText(this, "Gagal membuat sesi: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
        }
    }

    private fun confirmDelete(item: SessionItem) {
        AlertDialog.Builder(this)
            .setTitle("Hapus sesi?")
            .setMessage("\"${item.title}\" akan dihapus dari OpenCode.")
            .setPositiveButton("Hapus") { _, _ ->
                ioExecutor.execute {
                    runCatching { OpenCodeClient.deleteSession(this, item.id) }
                    runOnUiThread {
                        sessions.removeAll { it.id == item.id }
                        if (currentSessionId == item.id) {
                            currentSessionId = null
                            sessionTitleView.text = "OpenCode"
                            renderedSignature = ""
                            renderMessages(emptyList())
                            val next = sessions.firstOrNull()
                            if (next != null) selectSession(next) else newSession()
                        }
                        renderSessionList()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun sendPrompt() {
        val text = inputEdit.text.toString().trim()
        if (text.isBlank() || isSending) return
        val sid = currentSessionId ?: run {
            Toast.makeText(this, "Menyiapkan sesi…", Toast.LENGTH_SHORT).show()
            newSession()
            return
        }
        inputEdit.setText("")
        isSending = true
        typingRow.visibility = View.VISIBLE
        ioExecutor.execute {
            runCatching { OpenCodeClient.sendPrompt(this, sid, text) }
                .onFailure { err ->
                    runOnUiThread {
                        if (destroyed) return@runOnUiThread
                        isSending = false
                        typingRow.visibility = View.GONE
                        Toast.makeText(this, "Gagal mengirim: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
                .onSuccess { runOnUiThread { pollMessages() } }
        }
    }

    private fun pollMessages() {
        if (!isSending || destroyed) return
        val sid = currentSessionId ?: return
        ioExecutor.execute {
            val msgs = runCatching { OpenCodeClient.messages(this, sid) }.getOrDefault(emptyList())
            val active = runCatching { OcNative.activeSessions(this) }.getOrDefault(emptySet())
            runOnUiThread {
                if (destroyed || !isSending || currentSessionId != sid) return@runOnUiThread
                renderMessages(msgs)
                if (sid in active) {
                    typingRow.visibility = View.VISIBLE
                    mainHandler.postDelayed({ pollMessages() }, 1200)
                } else {
                    typingRow.visibility = View.GONE
                    isSending = false
                    refreshSessions()
                }
            }
        }
    }

    private fun refreshSessions() {
        ioExecutor.execute {
            val list = runCatching { OpenCodeClient.listSessions(this) }.getOrDefault(emptyList())
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                sessions.clear()
                sessions.addAll(list)
                renderSessionList()
                currentSessionId?.let { id ->
                    sessions.firstOrNull { it.id == id }?.let { sessionTitleView.text = it.title }
                }
            }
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
                v.animate().alpha(0f).setDuration(170).setInterpolator(DecelerateInterpolator())
                    .withEndAction { v.visibility = View.GONE; v.alpha = 1f }.start()
            }
        }
        show?.let { v ->
            v.animate().cancel()
            if (v.visibility != View.VISIBLE) {
                v.alpha = 0f
                v.visibility = View.VISIBLE
            }
            v.animate().alpha(1f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun checkServerAsync(onResult: (Boolean) -> Unit) {
        ioExecutor.execute {
            val online = runCatching { OcNative.isServerOnline(this) }.getOrDefault(false)
            runOnUiThread { if (!destroyed) onResult(online) }
        }
    }

    private fun showLoading(detail: String) {
        loadingDetail.text = detail
        animateSwap(show = loadingBox, hide = setupBox)
        statusView.text = "● menyiapkan"
        statusView.setTextColor(getColor(R.color.warn))
    }

    private fun hideLoading() {
        loadingBox.animate().cancel()
        loadingBox.animate().alpha(0f).setDuration(220).setInterpolator(DecelerateInterpolator())
            .withEndAction { loadingBox.visibility = View.GONE; loadingBox.alpha = 1f }.start()
        statusView.text = "● aktif"
        statusView.setTextColor(getColor(R.color.ok))
    }

    private fun showSetup(title: String, body: String) {
        setupTitle.text = title
        setupBody.text = body
        animateSwap(show = setupBox, hide = loadingBox)
        statusView.text = "● perlu setup"
        statusView.setTextColor(getColor(R.color.error))
    }

    private fun startRuntime() {
        if (destroyed) return
        lastError = ""
        updateModelChip()
        showLoading("Menyiapkan runtime OpenCode…")
        ioExecutor.execute {
            lastLog = ""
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
                                "Coba tekan Coba Lagi, atau buka ⚙ untuk memeriksa API key & mode."
                        )
                    } else {
                        serverPassword = pass
                        showLoading("Server siap, memuat sesi…")
                        waitForServer()
                    }
                }
            } catch (e: Exception) {
                lastError = e.message.orEmpty()
                runOnUiThread {
                    if (destroyed) return@runOnUiThread
                    showSetup("Gagal menyiapkan runtime", "$lastError\n\nCoba tekan Coba Lagi.")
                }
            }
        }
    }

    private fun waitForServer(attempt: Int = 0) {
        if (destroyed) return
        checkServerAsync { online ->
            if (online) loadChat()
            else if (attempt < 25) mainHandler.postDelayed({ waitForServer(attempt + 1) }, 400)
            else showSetup(
                "Server belum bisa dihubungi",
                "${Prefs.baseUrl(this@MainActivity)}/api/info belum merespons.\n\n${lastLog.take(400)}\n\n" +
                    "Coba tekan Coba Lagi atau matikan lalu nyalakan ulang aplikasi."
            )
        }
    }

    private fun loadChat() {
        if (destroyed) return
        showLoading("Memuat sesi OpenCode…")
        maybeStartMonitor()
        ioExecutor.execute {
            val list = runCatching { OpenCodeClient.listSessions(this) }.getOrDefault(emptyList())
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                sessions.clear()
                sessions.addAll(list)
                renderSessionList()
                val first = sessions.firstOrNull()
                if (first != null) {
                    selectSession(first)
                    hideLoading()
                } else {
                    newSession()
                }
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETTINGS && resultCode == RESULT_OK) {
            updateModelChip()
            RuntimeManager.stopServer()
            startRuntime()
        }
    }

    override fun onDestroy() {
        destroyed = true
        isSending = false
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
