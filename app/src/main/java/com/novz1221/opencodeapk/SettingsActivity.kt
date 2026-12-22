package com.novz1221.opencodeapk

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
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
import androidx.core.content.ContextCompat
import com.novz1221.opencodeapk.Prefs.autoStart
import com.novz1221.opencodeapk.Prefs.connectMode
import com.novz1221.opencodeapk.Prefs.notificationsEnabled
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort
import com.novz1221.opencodeapk.Prefs.selectedModel
import com.novz1221.opencodeapk.Ui.compact
import com.novz1221.opencodeapk.Ui.style
import org.json.JSONObject

class SettingsActivity : Activity() {
    private lateinit var modeGroup: RadioGroup
    private lateinit var modeDesc: TextView
    private lateinit var modelSpinner: Spinner
    private lateinit var customModelEdit: EditText
    private lateinit var portEdit: EditText
    private lateinit var autoStartCheck: CheckBox
    private lateinit var notifyCheck: CheckBox
    private lateinit var statusText: TextView
    private var receiver: BroadcastReceiver? = null
    private var applying = false
    private var currentMode = Prefs.MODE_MEDIUM

    private val spinnerValues = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        loadState()
        registerResultReceiver()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SettingsActivity, 18), Ui.dp(this@SettingsActivity, 20), Ui.dp(this@SettingsActivity, 18), Ui.dp(this@SettingsActivity, 32))
        }

        root.addView(sectionTitle("Pengaturan OpenCode", 21f))
        root.addView(note("Mengatur model & preset koneksi yang dipakai opencode di Termux. Perubahan diterapkan ke ~/.config/opencode/opencode.json tanpa menghapus API key."))

        root.addView(sectionTitle("Connect Mode", 16f))
        root.addView(note("Preset menggabungkan pilihan model + batas timeout/output."))
        modeGroup = RadioGroup(this).apply { orientation = LinearLayout.VERTICAL }
        val ids = mapOf(
            Prefs.MODE_LOW to View.generateViewId(),
            Prefs.MODE_MEDIUM to View.generateViewId(),
            Prefs.MODE_HIGH to View.generateViewId()
        )
        Prefs.PRESETS.forEach { (key, preset) ->
            val rb = RadioButton(this).apply {
                id = ids.getValue(key)
                text = "${preset.label} — ${preset.description}"
                setTextColor(getColor(R.color.accent))
                buttonTintList = getColorStateList(R.color.ok)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(Ui.dp(this@SettingsActivity, 4), Ui.dp(this@SettingsActivity, 6), 0, Ui.dp(this@SettingsActivity, 6))
            }
            modeGroup.addView(rb)
        }
        root.addView(modeGroup)
        modeDesc = note("")
        root.addView(modeDesc)
        modeGroup.setOnCheckedChangeListener { _, checkedId ->
            val key = ids.entries.firstOrNull { it.value == checkedId }?.key ?: return@setOnCheckedChangeListener
            currentMode = key
            modeDesc.text = "Preset ${Prefs.PRESETS.getValue(key).label}: model ${Prefs.PRESETS.getValue(key).model}"
            // When following preset, keep spinner at "Ikuti preset" so new mode takes effect.
            if (modelSpinner.selectedItemPosition == 0) {
                // no action needed
            }
        }

        root.addView(sectionTitle("Model", 16f))
        spinnerValues.clear()
        spinnerValues.add("")
        spinnerValues.addAll(Prefs.MODEL_OPTIONS)
        spinnerValues.add(Prefs.CUSTOM_MODEL)
        spinnerValues.add(Prefs.DEFAULT_MODEL)
        val spinnerLabels = spinnerValues.map {
            when (it) {
                "" -> "Ikuti preset connect mode"
                Prefs.CUSTOM_MODEL -> "Custom (ketik manual)…"
                Prefs.DEFAULT_MODEL -> "Default OpenCode (tidak diatur)"
                else -> it
            }
        }
        modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, spinnerLabels)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@SettingsActivity, 8) }
        }
        root.addView(modelSpinner)
        customModelEdit = EditText(this).apply {
            hint = "contoh: xingchi/gpt-6.3-astra"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@SettingsActivity, 12), Ui.dp(this@SettingsActivity, 10), Ui.dp(this@SettingsActivity, 12), Ui.dp(this@SettingsActivity, 10))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@SettingsActivity, 8) }
        }
        modelSpinner.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                customModelEdit.visibility = if (spinnerValues.getOrNull(position) == Prefs.CUSTOM_MODEL) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })
        root.addView(customModelEdit)
        root.addView(note("Pilih model dari provider xingchi (sesuai opencode.json kamu),Custom, atau biarkan OpenCode yang menentukan default."))

        root.addView(sectionTitle("Server & Notifikasi", 16f))
        portEdit = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(Prefs.serverPort.toString())
            setTextColor(getColor(R.color.accent_strong))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@SettingsActivity, 12), Ui.dp(this@SettingsActivity, 10), Ui.dp(this@SettingsActivity, 12), Ui.dp(this@SettingsActivity, 10))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 140), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val portRow = Ui.row(this).apply {
            addView(TextView(this@SettingsActivity).style(13.5f, getColor(R.color.accent)).apply { text = "Port server (127.0.0.1)" })
            addView(portEdit)
        }
        root.addView(portRow)

        autoStartCheck = CheckBox(this).apply {
            text = "Otomatis jalankan opencode serve saat aplikasi dibuka"
            setTextColor(getColor(R.color.accent))
            buttonTintList = getColorStateList(R.color.ok)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        root.addView(autoStartCheck)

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
        root.addView(note("Pemantauan berjalan sebagai foreground service Ringan dan mendeteksi sesi yang selesai dari /api/session/active."))

        statusText = note("")
        root.addView(statusText)

        val applyBtn = Button(this).apply {
            text = "Simpan & Terapkan"
            setTextColor(getColor(R.color.bg))
            setBackgroundColor(getColor(R.color.ok))
            val p = Ui.dp(this@SettingsActivity, 14)
            setPadding(p, Ui.dp(this@SettingsActivity, 12), p, Ui.dp(this@SettingsActivity, 12))
            setOnClickListener { saveAndApply() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(this@SettingsActivity, 14) }
        }
        root.addView(applyBtn)

        val toolsRow = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = Ui.dp(this@SettingsActivity, 8) }
            gravity = Gravity.START
        }
        toolsRow.addView(Ui.compact(this, "Tes Koneksi").apply { setOnClickListener { testConnection() } })
        toolsRow.addView(Ui.compact(this, "Panduan Setup").apply { setOnClickListener { showSetupGuide() } })
        root.addView(toolsRow)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionTitle(text: String, size: Float): TextView =
        TextView(this).style(size, getColor(R.color.accent_strong), bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@SettingsActivity, 18)
                bottomMargin = Ui.dp(this@SettingsActivity, 8)
            }
        }

    private fun note(text: String): TextView =
        TextView(this).style(12.5f, getColor(R.color.muted)).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = Ui.dp(this@SettingsActivity, 6) }
        }

    private fun loadState() {
        currentMode = Prefs.connectMode
        val modeIds = mapOf(
            Prefs.MODE_LOW to 0,
            Prefs.MODE_MEDIUM to 1,
            Prefs.MODE_HIGH to 2
        )
        modeGroup.check(modeGroup.getChildAt(modeIds[currentMode] ?: 1).id)
        modeDesc.text = "Preset ${Prefs.PRESETS.getValue(currentMode).label}: model ${Prefs.PRESETS.getValue(currentMode).model}"

        val saved = Prefs.selectedModel
        val index = when {
            saved.isBlank() -> 0
            saved == Prefs.DEFAULT_MODEL -> spinnerValues.indexOf(Prefs.DEFAULT_MODEL)
            saved == Prefs.CUSTOM_MODEL -> spinnerValues.indexOf(Prefs.CUSTOM_MODEL)
            spinnerValues.contains(saved) -> spinnerValues.indexOf(saved)
            else -> {
                customModelEdit.setText(saved)
                spinnerValues.indexOf(Prefs.CUSTOM_MODEL)
            }
        }
        modelSpinner.setSelection(if (index >= 0) index else 0)
        autoStartCheck.isChecked = Prefs.autoStart
        notifyCheck.isChecked = Prefs.notificationsEnabled
    }

    private fun saveAndApply() {
        if (applying) return
        val port = portEdit.text.toString().trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(this, "Port tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        val chosen = spinnerValues.getOrNull(modelSpinner.selectedItemPosition).orEmpty()
        val modelToStore = when (chosen) {
            "" -> ""
            Prefs.CUSTOM_MODEL -> customModelEdit.text.toString().trim().also {
                if (it.isBlank()) {
                    Toast.makeText(this, "Isi model custom terlebih dahulu", Toast.LENGTH_SHORT).show()
                    return
                }
            }
            else -> chosen
        }
        if (!TermuxBridge.isTermuxInstalled(this) || !TermuxBridge.hasRunCommandPermission(this)) {
            Toast.makeText(this, "Izin RUN_COMMAND Termux belum aktif. Lihat Panduan Setup.", Toast.LENGTH_LONG).show()
            showSetupGuide()
            return
        }
        applying = true
        Prefs.serverPort = port
        Prefs.connectMode = currentMode
        Prefs.selectedModel = modelToStore
        Prefs.autoStart = autoStartCheck.isChecked
        Prefs.notificationsEnabled = notifyCheck.isChecked
        if (!notifyCheck.isChecked) stopService(Intent(this, TaskMonitorService::class.java))

        val preset = Prefs.preset(this)
        val patch = JSONObject().apply {
            Prefs.effectiveModel(this@SettingsActivity)?.let { put("model", it) }
            put("timeout", preset.timeoutMs)
            put("headerTimeout", preset.headerTimeoutMs)
            put("maxBytes", preset.maxBytes)
        }
        statusText.text = "Menerapkan konfigurasi ke Termux…"
        TermuxBridge.sendScript(
            this,
            TermuxBridge.configScript(patch.toString()),
            TermuxBridge.REQ_APPLY_CONFIG,
            "OpenCode APK: terapkan pengaturan"
        )
    }

    private fun registerResultReceiver() {
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != TermuxBridge.ACTION_RESULT) return
                val requestId = intent.getStringExtra(TermuxBridge.EXTRA_REQUEST_ID).orEmpty()
                if (requestId != TermuxBridge.REQ_APPLY_CONFIG) return
                val stdout = intent.getStringExtra(TermuxBridge.EXTRA_STDOUT).orEmpty()
                val stderr = intent.getStringExtra(TermuxBridge.EXTRA_STDERR).orEmpty()
                val errmsg = intent.getStringExtra(TermuxBridge.EXTRA_ERRMSG).orEmpty()
                if (stdout.contains("OPENCODE_APK_CONFIG_OK")) {
                    statusText.text = "Konfigurasi berhasil. Menyalakan ulang server…"
                    TermuxBridge.sendScript(
                        this@SettingsActivity,
                        TermuxBridge.bootstrapScript(Prefs.serverPort),
                        TermuxBridge.REQ_START_SERVER,
                        "OpenCode APK: mulai ulang server"
                    )
                    setResult(RESULT_OK)
                    finish()
                } else {
                    applying = false
                    val detail = listOf(stdout, stderr, errmsg).filter { it.isNotBlank() }.joinToString("\n").take(400)
                    statusText.text = "Gagal menerapkan:\n$detail"
                    Toast.makeText(this@SettingsActivity, "Gagal menerapkan konfigurasi", Toast.LENGTH_LONG).show()
                }
            }
        }
        val filter = IntentFilter(TermuxBridge.ACTION_RESULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun testConnection() {
        if (Prefs.serverPassword.isBlank()) {
            Toast.makeText(this, "Belum ada password server. Buka aplikasi utama dulu.", Toast.LENGTH_SHORT).show()
            return
        }
        statusText.text = "Menguji koneksi…"
        OpenCodeApi.async({ OpenCodeApi.serverInfo(this) }) { result ->
            runOnUiThread {
                result.onSuccess { info ->
                    statusText.text = "Terhubung ✓ OpenCode v${info.optString("version")} di ${Prefs.baseUrl(this)}"
                }.onFailure { err ->
                    statusText.text = "Tidak terhubung: ${err.message}"
                }
            }
        }
    }

    private fun showSetupGuide() {
        val guide = "1. Pasang Termux (F-Droid) & opencode v2.\n" +
            "2. Pengaturan Android → Aplikasi → OpenCode APK → Izin → aktifkan \"Run commands in Termux environment\".\n" +
            "3. Jalankan di Termux:\n   ${TermuxBridge.SETUP_COMMAND}\n" +
            "4. (Opsional) Aktifkan \"Draw over other apps\" untuk Termux.\n" +
            "5. Kembali ke aplikasi utama dan tekan Coba Lagi."
        android.app.AlertDialog.Builder(this)
            .setTitle("Panduan Setup Termux")
            .setMessage(guide)
            .setPositiveButton("Salin Perintah") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Termux setup", TermuxBridge.SETUP_COMMAND))
                Toast.makeText(this, "Perintah disalin", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF && grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            notifyCheck.isChecked = false
            Prefs.notificationsEnabled = false
        }
    }

    override fun onDestroy() {
        receiver?.let { unregisterReceiver(it) }
        receiver = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_NOTIF = 7101
    }
}
