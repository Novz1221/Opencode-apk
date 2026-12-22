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
import com.novz1221.opencodeapk.Prefs.apiKey
import com.novz1221.opencodeapk.Prefs.baseURL
import com.novz1221.opencodeapk.Prefs.connectMode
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
    private lateinit var keyEdit: EditText
    private lateinit var urlEdit: EditText
    private lateinit var portEdit: EditText
    private lateinit var notifyCheck: CheckBox
    private lateinit var statusText: TextView
    private var currentMode = Prefs.MODE_MEDIUM
    private val spinnerValues = mutableListOf<String>()
    private val modeIds = mapOf(
        Prefs.MODE_LOW to ViewId.LOW,
        Prefs.MODE_MEDIUM to ViewId.MEDIUM,
        Prefs.MODE_HIGH to ViewId.HIGH
    )

    private object ViewId {
        const val LOW = 9101
        const val MEDIUM = 9102
        const val HIGH = 9103
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        root.addView(note("Semua berjalan mandiri di aplikasi ini. Perubahan akan menerapkan ulang konfigurasi & menyalakan ulang server."))

        root.addView(sectionTitle("Connect Mode", 16f))
        root.addView(note("Preset gabungan model + timeout + batas output."))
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
            if (modelSpinner.selectedItemPosition == 0) {
                modelSpinner.setSelection(0)
            }
        }

        root.addView(sectionTitle("Model", 16f))
        spinnerValues.clear()
        spinnerValues.add("")
        spinnerValues.addAll(Prefs.MODEL_OPTIONS)
        val labels = spinnerValues.map { if (it.isBlank()) "Ikuti preset Connect Mode" else it }
        modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(this@SettingsActivity, 10) }
        }
        root.addView(modelSpinner)

        root.addView(sectionTitle("Provider & API Key", 16f))
        urlEdit = EditText(this).apply {
            hint = "https://api.xingchiapi.com/v1"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(this@SettingsActivity, 8) }
        }
        keyEdit = EditText(this).apply {
            hint = "API key (sk-…)"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(this@SettingsActivity, 6) }
        }
        root.addView(note("Opsional — kosongkan untuk memakai Connect / provider bawaan OpenCode"))
        root.addView(note("Base URL (OpenAI-compatible)"))
        root.addView(urlEdit)
        root.addView(note("API Key — tersimpan hanya di perangkat ini"))
        root.addView(keyEdit)

        root.addView(sectionTitle("Server & Notifikasi", 16f))
        portEdit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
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
        toolsRow.addView(compact(this, "Tes Koneksi").apply { setOnClickListener { testConnection() } })
        toolsRow.addView(compact(this, "Connect OpenCode").apply { setOnClickListener { performConnect("OpenCode") } })
        toolsRow.addView(compact(this, "Integrasi Lain").apply { setOnClickListener { showTargetChooser() } })
        root.addView(toolsRow)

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
        urlEdit.setText(baseURL)
        keyEdit.setText(apiKey)
        notifyCheck.isChecked = notificationsEnabled
    }

    private fun saveAndApply() {
        val port = portEdit.text.toString().trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(this, "Port tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        val key = keyEdit.text.toString().trim()
        val url = urlEdit.text.toString().trim()
        if (url.isBlank() || !url.startsWith("http")) {
            Toast.makeText(this, "Base URL tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        serverPort = port
        apiKey = key
        baseURL = url
        connectMode = currentMode
        selectedModel = spinnerValues.getOrNull(modelSpinner.selectedItemPosition).orEmpty()
        notificationsEnabled = notifyCheck.isChecked
        if (!notifyCheck.isChecked) stopService(Intent(this, TaskMonitorService::class.java))

        RuntimeManager.applySettings(this)
        statusText.text = "Konfigurasi disimpan. Menyalakan ulang OpenCode…"
        setResult(RESULT_OK)
        finish()
    }

    private fun showTargetChooser() {
        statusText.text = "Mengambil daftar integrasi…"
        Thread {
            val targets = runCatching { RuntimeManager.authTargets(this) }
                .getOrDefault(emptyList())
            runOnUiThread {
                statusText.text = ""
                val items = (targets + "Ketik ID/name manual…").toTypedArray()
                android.app.AlertDialog.Builder(this)
                    .setTitle("Integrasi Lain")
                    .setMessage("Pilih provider/integrasi untuk login:")
                    .setItems(items) { _, which ->
                        if (which == items.size - 1) showManualTargetDialog()
                        else performConnect(items[which])
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        }.start()
    }

    private fun showManualTargetDialog() {
        val input = EditText(this).apply {
            hint = "contoh: OpenCode atau openai"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10), dp(this@SettingsActivity, 12), dp(this@SettingsActivity, 10))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("ID / Nama Integrasi")
            .setView(input)
            .setPositiveButton("Connect") { _, _ ->
                performConnect(input.text.toString().trim())
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun performConnect(target: String) {
        if (target.isBlank()) return
        statusText.text = "Menghubungkan $target…"
        Thread {
            val output = runCatching { RuntimeManager.authLogin(this, target) }
                .getOrDefault("Gagal menjalankan auth login $target.")
            runOnUiThread {
                statusText.text = "Output Connect ($target):"
                val url = Regex("https?://[^\\s\\]\\)]+").find(output)?.value
                val dialog = android.app.AlertDialog.Builder(this)
                    .setTitle("Connect $target")
                    .setMessage(output.take(1400))
                    .setPositiveButton("Tutup", null)
                if (url != null) {
                    dialog.setNeutralButton("Buka Browser") { _, _ ->
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        } catch (_: Exception) {
                            Toast.makeText(this, "Tidak ada browser", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                dialog.show()
            }
        }.start()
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
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val REQ_NOTIF = 7101
    }
}
