package com.novz1221.opencodeapk

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.novz1221.opencodeapk.Prefs.externalMode
import com.novz1221.opencodeapk.Prefs.serverPassword
import java.util.Locale
import java.util.concurrent.Executors

/** Floating microphone overlay that works outside the app and forwards speech to OpenCode. */
class FloatingMicService : Service() {
    private var overlay: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var recognizer: SpeechRecognizer? = null
    private var statusView: TextView? = null
    private var listening = false
    private val io = Executors.newSingleThreadExecutor()
    private var lastX = 0f
    private var lastY = 0f

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Mic Mengambang OpenCode", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(1003, notification())
        if (Build.VERSION.SDK_INT >= 26 && !android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        buildOverlay()
    }

    private fun notification(): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_opencode)
        .setContentTitle("Mic mengambang aktif")
        .setContentText("Ketuk 🎤 di mana saja untuk memerintah OpenCode")
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private fun buildOverlay() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 260
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(8, 8, 8, 8)
        }
        statusView = TextView(this).apply {
            text = "🎤 ketuk"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(200, 20, 22, 27))
            setPadding(12, 6, 12, 6)
            visibility = View.GONE
        }
        val mic = Button(this).apply {
            text = "🎤"
            textSize = 22f
            setBackgroundColor(Color.rgb(0x4A, 0xDE, 0x80))
            setTextColor(Color.rgb(0x10, 0x11, 0x14))
            val size = Ui.dp(this@FloatingMicService, 52)
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
        box.addView(statusView)
        box.addView(mic)
        overlay = box

        mic.setOnClickListener {
            if (listening) stopListening() else startListening()
        }
        box.setOnTouchListener { v, event ->
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { lastX = event.rawX - p.x; lastY = event.rawY - p.y }
                MotionEvent.ACTION_MOVE -> {
                    p.x = (event.rawX - lastX).toInt()
                    p.y = (event.rawY - lastY).toInt()
                    try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
                }
            }
            false
        }
        try { wm.addView(box, params) } catch (e: Exception) {
            Log.e(TAG, "overlay error", e)
            stopSelf()
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            initRecognizer()
        } else {
            setStatus("Izinkan Mic di ⚙")
        }
    }

    private fun initRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    listening = true
                    setStatus("Mendengarkan…", persistent = true)
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) {
                    listening = false
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "SpeechRecognizer butuh internet (Google)"
                        SpeechRecognizer.ERROR_AUDIO -> "Gagal akses mic"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin RECORD_AUDIO belum aktif"
                        else -> "Mic error $error"
                    }
                    setStatus(msg, persistent = false)
                    Toast.makeText(this@FloatingMicService, msg, Toast.LENGTH_SHORT).show()
                }
                override fun onResults(results: android.os.Bundle?) {
                    listening = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) handleVoice(text)
                    else setStatus("Tidak terdengar", persistent = false)
                }
                override fun onPartialResults(partial: android.os.Bundle?) {
                    val text = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) setStatus(text, persistent = true)
                }
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
        }
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Izinkan Mic di ⚙")
            return
        }
        initRecognizer()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toString())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer?.startListening(intent)
            setStatus("Mendengarkan…", persistent = true)
        } catch (e: Exception) {
            setStatus("Gagal mulai mic")
        }
    }

    private fun stopListening() {
        try { recognizer?.stopListening() } catch (_: Exception) {}
        listening = false
    }

    private fun setStatus(text: String, persistent: Boolean = false) {
        runOnUiThread {
            statusView?.text = text.take(120)
            statusView?.visibility = View.VISIBLE
            if (!persistent) {
                statusView?.postDelayed({ statusView?.visibility = View.GONE }, 3500)
            }
        }
    }

    private fun runOnUiThread(block: () -> Unit) {
        android.os.Handler(android.os.Looper.getMainLooper()).post(block)
    }

    private fun handleVoice(text: String) {
        val lower = text.trim().lowercase(Locale.getDefault())
        // Privileged shell command via Shizuku when authorized.
        if ((lower.startsWith("shell ") || lower.startsWith("adb ")) && ShellBridge.isGranted()) {
            val cmd = text.substringAfter(' ').trim()
            io.execute {
                val out = ShellBridge.runAsShell(cmd)
                setStatus("shell: ${out.take(100)}")
            }
            return
        }
        // Quick local actions
        if (lower.contains("buka kamera")) {
            try {
                startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                setStatus("Membuka kamera")
            } catch (_: Exception) {
                setStatus("Kamera tidak tersedia")
            }
            return
        }
        if (lower.startsWith("buka ")) {
            val query = lower.removePrefix("buka ").trim()
            io.execute {
                val apps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
                val match = apps.firstOrNull { app ->
                    val label = app.loadLabel(packageManager).toString().lowercase(Locale.getDefault())
                    label.contains(query) || app.packageName.contains(query)
                }
                runOnUiThread {
                    if (match != null) {
                        val i = packageManager.getLaunchIntentForPackage(match.packageName)
                        if (i != null) {
                            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            setStatus("Membuka ${match.loadLabel(packageManager)}")
                        } else setStatus("App tidak bisa dibuka")
                    } else setStatus("App '$query' tidak ketemu")
                }
            }
            return
        }
        // Default: send to OpenCode chat (auto-start bundled server if needed)
        setStatus("Terdeteksi: ${text.take(80)}")
        runOnUiThread {
            Toast.makeText(this, "Terdeteksi: ${text.take(100)}", Toast.LENGTH_SHORT).show()
        }
        io.execute {
            try {
                ensureServer(ctx = this)
                val sessionId = OpenCodeClient.listSessions(this).firstOrNull()?.id
                    ?: OpenCodeClient.createSession(this).id
                OpenCodeClient.sendPrompt(this, sessionId, text)
                setStatus("✓ Terkirim ke OpenCode", persistent = false)
                Notifications.notifyDone(this, "Perintah suara terkirim", text.take(160))
            } catch (e: Exception) {
                val err = "Gagal kirim ke OpenCode: ${e.message?.take(100)}"
                setStatus(err, persistent = false)
                runOnUiThread { Toast.makeText(this, err, Toast.LENGTH_LONG).show() }
                Notifications.notifyDone(this, "Mic gagal mengirim", err)
            }
        }
    }

    private fun ensureServer(ctx: android.content.Context) {
        if (Prefs.externalMode) return
        if (OcNative.isServerOnline(ctx)) return
        RuntimeManager.prepare(ctx) {}
        RuntimeManager.applySettings(ctx)
        val pass = RuntimeManager.startServer(ctx) {}
        if (!pass.isNullOrBlank()) Prefs.serverPassword = pass
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        stopListening()
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { overlay?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } } catch (_: Exception) {}
        io.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "OpenCodeMic"
        private const val CHANNEL = "opencode_mic"
    }
}
