package com.novz1221.opencodeapk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.novz1221.opencodeapk.Prefs.connectMode
import com.novz1221.opencodeapk.Prefs.floatingMic
import com.novz1221.opencodeapk.Prefs.useShizuku
import com.novz1221.opencodeapk.Prefs.externalHost
import com.novz1221.opencodeapk.Prefs.externalMode
import com.novz1221.opencodeapk.Prefs.externalPassword
import com.novz1221.opencodeapk.Prefs.externalPort
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.selectedModel
import com.novz1221.opencodeapk.Prefs.serverPort
import com.novz1221.opencodeapk.Ui.compact
import com.novz1221.opencodeapk.Ui.dp
import com.novz1221.opencodeapk.Ui.row
import com.novz1221.opencodeapk.Ui.style

class SettingsActivity : Activity() {
    private lateinit var modeGroup: RadioGroup
    private lateinit var modeDesc: TextView
    private lateinit var modelSpinner: Spinner
    private lateinit var portEdit: EditText
    private lateinit var notifyCheck: CheckBox
    private lateinit var extCheck: CheckBox
    private lateinit var extHostEdit: EditText
    private lateinit var extPortEdit: EditText
    private lateinit var extPassEdit: EditText
    private lateinit var micCheck: CheckBox
    private lateinit var statusText: TextView
    private val shizukuListener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQ_SHIZUKU) {
            val ok = grantResult == PackageManager.PERMISSION_GRANTED
            useShizuku = ok
            statusText.text = if (ok) "Shizuku / ADB shell aktif ✓" else "Izin Shizuku ditolak"
            invalidateOptionsMenu()
        }
    }
    private var currentMode = Prefs.MODE_MEDIUM
    private val spinnerValues = mutableListOf<String>()
    private val modeIds = mapOf(
        Prefs.MODE_LOW to 9101,
        Prefs.MODE_MEDIUM to 9102,
        Prefs.MODE_HIGH to 9103
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuListener) } catch (_: Exception) {}
        buildUi()
        loadState()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@SettingsActivity, 18), dp(this@SettingsActivity, 20), dp(this@SettingsActivity, 18), dp(this@SettingsActivity, 32))
        }

        root.addView(sectionTitle("Pengaturan OpenCode", 21f))
        root.addView(note("Memakai model gratis bawaan official OpenCode — tidak butuh API key atau login, sama seperti menjalankan `opencode` di Termux."))

        root.addView(sectionTitle("Connect Mode", 16f))
        root.addView(note("Preset model gratis + batas output."))
        modeGroup = RadioGroup(this).apply { orientation = LinearLayout.VERTICAL }
        Prefs.PRESETS.forEach { (key, preset) ->
            modeGroup.addView(RadioButton(this).apply {
                id = modeIds.getValue(key)
                text = "${preset.label} — ${preset.description}"
                setTextColor(getColor(R.color.accent))
                buttonTintList = getColorStateList(R.color.ok)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(this@SettingsActivity, 4), dp(this@SettingsActivity, 6), 0, dp(this@SettingsActivity, 6))
            })
        }
        root.addView(modeGroup)
        modeDesc = note("")
        root.addView(modeDesc)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val key = modeIds.entries.firstOrNull { it.value == checkedId }?.key ?: return@setOnCheckedChangeListener
            currentMode = key
            modeDesc.text = "Preset ${Prefs.PRESETS.getValue(key).label}: model ${Prefs.PRESETS.getValue(key).model}"
            if (modelSpinner.selectedItemPosition == 0) modelSpinner.setSelection(0)
        }

        root.addView(sectionTitle("Model Gratis OpenCode", 16f))
        spinnerValues.clear()
        spinnerValues.add("")
        spinnerValues.addAll(Prefs.MODEL_OPTIONS)
        spinnerValues.add(Prefs.DEFAULT_MODEL)
        val labels = spinnerValues.map {
            when (it) {
                "" -> "Ikuti preset Connect Mode"
                Prefs.DEFAULT_MODEL -> "Default OpenCode (tidak diatur)"
                else -> it
            }
        }
        modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(this@SettingsActivity, 10) }
        }
        root.addView(modelSpinner)

        root.addView(sectionTitle("Connect ke Termux (opsional)", 16f))
        extCheck = CheckBox(this).apply {
            text = "Mode Termux — pakai opencode serve dari aplikasi Termux"
            setTextColor(getColor(R.color.accent))
            buttonTintList = getColorStateList(R.color.ok)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        root.addView(extCheck)
        root.addView(note("Di Termux jalankan: opencode serve --hostname 127.0.0.1 --port 4096\nLalu tempel baris `server password …` di bawah. Config, repo, & sesi Termux langsung dipakai."))
        extHostEdit = EditText(this).apply {
            setTextColor(getColor(R.color.accent_strong)); setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8))
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        extPortEdit = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(getColor(R.color.accent_strong))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8))
            layoutParams = LinearLayout.LayoutParams(dp(this@SettingsActivity, 100), WRAP).apply { setMargins(dp(this@SettingsActivity, 6), 0, 0, 0) }
        }
        val extRow = row(this)
        extRow.addView(extHostEdit)
        extRow.addView(extPortEdit)
        root.addView(extRow)
        extPassEdit = EditText(this).apply {
            hint = "server password dari Termux"
            setTextColor(getColor(R.color.accent_strong)); setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 6) }
        }
        root.addView(extPassEdit)

        root.addView(sectionTitle("Server & Notifikasi", 16f))
        portEdit = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(serverPort.toString())
            setTextColor(getColor(R.color.accent_strong))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10))
            layoutParams = LinearLayout.LayoutParams(dp(this@SettingsActivity, 140), WRAP)
        }
        val portRow = row(this).apply {
            addView(TextView(this@SettingsActivity).style(13.5f, getColor(R.color.accent)).apply { text = "Port lokal (127.0.0.1)" })
            addView(portEdit)
        }
        root.addView(portRow)

        notifyCheck = CheckBox(this).apply {
            text = "Notifikasi saat OpenCode selesai mengerjakan tugas"
            setTextColor(getColor(R.color.accent))
            buttonTintList = getColorStateList(R.color.ok)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setOnCheckedChangeListener { _, checked ->
                if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                }
            }
        }
        root.addView(notifyCheck)

        statusText = note("")
        root.addView(statusText)

        val applyBtn = Button(this).apply {
            text = "Simpan & Terapkan"
            setTextColor(getColor(R.color.bg))
            setBackgroundColor(getColor(R.color.ok))
            val p = dp(this@SettingsActivity, 14)
            setPadding(p, dp(this@SettingsActivity, 12), p, dp(this@SettingsActivity, 12))
            setOnClickListener { saveAndApply() }
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 12) }
        }
        root.addView(applyBtn)

        val toolsRow = row(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 8) }
            gravity = Gravity.START
        }
        toolsRow.addView(compact(this, "🐚 Terminal / Pkg").apply {
            setOnClickListener { startActivity(Intent(this@SettingsActivity, TerminalActivity::class.java)) }
        })
        toolsRow.addView(compact(this, "Tes Koneksi").apply { setOnClickListener { testConnection() } })
        toolsRow.addView(compact(this, "📁 Storage").apply { setOnClickListener { requestStorageAccess() } })
        root.addView(toolsRow)

        val accessRow1 = row(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 8) }
            gravity = Gravity.START
        }
        accessRow1.addView(compact(this, "♿ Aksesibilitas").apply {
            setOnClickListener { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        accessRow1.addView(compact(this, "🖥 Tangkap Layar").apply {
            setOnClickListener {
                val mpm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_SCREEN)
            }
        })
        root.addView(accessRow1)

        val accessRow2 = row(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 8) }
            gravity = Gravity.START
        }
        accessRow2.addView(compact(this, "⚙ Izin Khusus").apply { setOnClickListener { openSpecialSettings() } })
        accessRow2.addView(compact(this, "🎥 Media").apply { setOnClickListener { requestMediaPermissions() } })
        root.addView(accessRow2)

        root.addView(sectionTitle("ADB / Shizuku & Mic Mengambang", 16f))
        micCheck = CheckBox(this).apply {
            text = "🎤 Tombol Mic mengambang (pakai di luar aplikasi)"
            setTextColor(getColor(R.color.accent))
            buttonTintList = getColorStateList(R.color.ok)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            setOnCheckedChangeListener { _, checked ->
                if (checked && !canOverlayMic()) {
                    isChecked = false
                    requestOverlayMic()
                } else {
                    floatingMic = checked
                    if (checked) {
                        androidx.core.content.ContextCompat.startForegroundService(this@SettingsActivity, Intent(this@SettingsActivity, FloatingMicService::class.java))
                        statusText.text = "Mic mengambang aktif ✓"
                    } else {
                        stopService(Intent(this@SettingsActivity, FloatingMicService::class.java))
                        statusText.text = "Mic mengambang dimatikan"
                    }
                }
            }
        }
        root.addView(micCheck)
        root.addView(note("Ketuk 🎤 di mana saja → ucapkan perintah (atau 'shell <cmd>' bila Shizuku aktif); dikirim ke OpenCode / membuka app."))
        val adbRow = row(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(this@SettingsActivity, 6) }
            gravity = Gravity.START
        }
        adbRow.addView(compact(this, "🔌 ADB / Shizuku").apply { setOnClickListener { setupShizuku() } })
        adbRow.addView(compact(this, "Izin Overlay+Mic").apply { setOnClickListener { requestOverlayMic() } })
        root.addView(adbRow)
        root.addView(note(ShellBridge.statusText(this) + " · Overlay: ${if (android.provider.Settings.canDrawOverlays(this)) "✓" else "✗"}"))

        root.addView(note("Status: Storage ${if (hasStorageAccess()) "✓" else "✗"} · Accessibility ${if (OpenCodeAccessibilityService.isEnabled(this)) "✓" else "✗"} · Overlay ${if (android.provider.Settings.canDrawOverlays(this)) "✓" else "✗"}"))
        root.addView(note("Tangkap layar realtime: /sdcard tidak dipakai, frame JPEG ada di filesDir/screen/latest.jpg & http://127.0.0.1:4101/latest.jpg. Kontrol gestur butuh Accessibility aktif (/control?tap=x,y, /ui.xml)."))

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionTitle(text: String, size: Float): TextView =
        TextView(this).style(size, getColor(R.color.accent_strong), bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = dp(this@SettingsActivity, 18)
                bottomMargin = dp(this@SettingsActivity, 8)
            }
        }

    private fun note(text: String): TextView =
        TextView(this).style(12.5f, getColor(R.color.muted)).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(this@SettingsActivity, 6) }
        }

    private fun loadState() {
        currentMode = connectMode
        modeGroup.check(modeGroup.getChildAt(
            when (currentMode) {
                Prefs.MODE_LOW -> 0
                Prefs.MODE_HIGH -> 2
                else -> 1
            }
        ).id)
        modeDesc.text = "Preset ${Prefs.PRESETS.getValue(currentMode).label}: model ${Prefs.PRESETS.getValue(currentMode).model}"
        val saved = selectedModel
        val pos = if (saved.isBlank()) 0 else spinnerValues.indexOf(saved).coerceAtLeast(0)
        modelSpinner.setSelection(pos)
        notifyCheck.isChecked = notificationsEnabled
        extCheck.isChecked = externalMode
        extHostEdit.setText(externalHost)
        extPortEdit.setText(externalPort.toString())
        extPassEdit.setText(externalPassword)
        micCheck.isChecked = floatingMic && canOverlayMic()
    }

    private fun canOverlayMic(): Boolean =
        android.provider.Settings.canDrawOverlays(this) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestOverlayMic() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            try {
                startActivity(Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName")
                ))
            } catch (_: Exception) {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
            }
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_OVERLAY_MIC)
            return
        }
        statusText.text = "Izin Overlay + Mic sudah aktif ✓"
    }

    private fun setupShizuku() {
        if (ShellBridge.isGranted()) {
            useShizuku = true
            Toast.makeText(this, "Shizuku / ADB shell aktif ✓", Toast.LENGTH_SHORT).show()
            statusText.text = "Shizuku aktif ✓ — buka 🐚 untuk pakai shell ADB"
            return
        }
        if (ShellBridge.binderAlive()) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Izin Shizuku")
                .setMessage("Shizuku sudah Running, tapi aplikasi ini belum diizinkan. Pilih Minta Izin atau buka Shizuku → Aplikasi → izinkan OpenCode APK.")
                .setPositiveButton("Minta Izin") { _, _ ->
                    ShellBridge.requestPermission(REQ_SHIZUKU)
                    statusText.text = "Menunggu izin Shizuku…"
                }
                .setNeutralButton("Buka Shizuku") { _, _ ->
                    val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                    if (i != null) startActivity(i)
                }
                .setNegativeButton("Tutup", null)
                .show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Shizuku belum terhubung ke APK")
            .setMessage("Kalau aplikasi Shizuku sudah Running, APK ini perlu di-restart agar binder Shizuku terbaca ulang.\n\nAtau buka Shizuku → Start via Wireless debugging bila belum Running.")
            .setPositiveButton("Restart APK") { _, _ ->
                android.os.Process.killProcess(android.os.Process.myPid())
            }
            .setNeutralButton("Buka Shizuku") { _, _ ->
                val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (i != null) startActivity(i)
                else try {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (_: Exception) {}
            }
            .setNegativeButton("Tutup", null)
            .show()
        statusText.text = ShellBridge.statusText(this)
    }

    private fun saveAndApply() {
        val port = portEdit.text.toString().trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(this, "Port tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        serverPort = port
        connectMode = currentMode
        selectedModel = spinnerValues.getOrNull(modelSpinner.selectedItemPosition).orEmpty()
        notificationsEnabled = notifyCheck.isChecked
        if (!notifyCheck.isChecked) stopService(Intent(this, TaskMonitorService::class.java))

        externalMode = extCheck.isChecked
        val extPortVal = extPortEdit.text.toString().trim().toIntOrNull()
        if (extPortVal == null || extPortVal !in 1..65535) {
            Toast.makeText(this, "Port Termux tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        externalPort = extPortVal
        externalHost = extHostEdit.text.toString().trim().ifBlank { "127.0.0.1" }
        externalPassword = extPassEdit.text.toString().trim()

        if (!externalMode) RuntimeManager.applySettings(this)
        statusText.text = if (externalMode) "Mode Termux aktif ✓" else "Konfigurasi disimpan. Menyalakan ulang OpenCode…"
        setResult(RESULT_OK)
        finish()
    }

    private fun hasStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else {
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStorageAccess() {
        if (hasStorageAccess()) {
            Toast.makeText(this, "Akses storage sudah aktif ✓", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                REQ_STORAGE
            )
        }
    }

    private fun openSpecialSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                startActivity(Intent(
                    "android.settings.MANAGE_SPECIAL_APP_SETTINGS",
                    android.net.Uri.parse("package:$packageName")
                ))
                return
            } catch (_: Exception) {}
        }
        startActivity(Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:$packageName")
        ))
    }

    private fun requestMediaPermissions() {
        val perms = mutableListOf<String>(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        }
        requestPermissions(perms.toTypedArray(), REQ_MEDIA)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SCREEN && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenControlService::class.java).apply {
                putExtra("result_code", resultCode)
                putExtra("data", data)
            }
            androidx.core.content.ContextCompat.startForegroundService(this, i)
            statusText.text = "Tangkap layar aktif ✓ (127.0.0.1:4101)"
        }
    }

    override fun onResume() {
        super.onResume()
        statusText.text = if (hasStorageAccess()) "Storage: aktif ✓" else "Storage: belum diizinkan"
    }

    private fun testConnection() {
        Thread {
            val online = runCatching { OcNative.isServerOnline(this) }.getOrDefault(false)
            runOnUiThread {
                statusText.text = if (online) "Terhubung ✓ ${Prefs.baseUrl(this)}/api/info"
                else "Tidak terhubung ke ${Prefs.baseUrl(this)}"
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            notifyCheck.isChecked = false
            notificationsEnabled = false
        }
        if (requestCode == REQ_STORAGE) {
            statusText.text = if (hasStorageAccess()) "Storage: aktif ✓" else "Storage: ditolak"
        }
        if (requestCode == REQ_OVERLAY_MIC) {
            statusText.text = if (canOverlayMic()) "Overlay + Mic aktif ✓ — centang Mic Mengambang" else "Izin Mic ditolak"
        }
    }

    override fun onDestroy() {
        try { rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuListener) } catch (_: Exception) {}
        super.onDestroy()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val REQ_NOTIF = 7101
        const val REQ_STORAGE = 7102
        const val REQ_MEDIA = 7103
        const val REQ_SCREEN = 7104
        const val REQ_OVERLAY_MIC = 7105
        const val REQ_SHIZUKU = 7106
    }
}
