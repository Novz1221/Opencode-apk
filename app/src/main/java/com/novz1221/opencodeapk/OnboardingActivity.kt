package com.novz1221.opencodeapk

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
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
import com.novz1221.opencodeapk.Prefs.onboardingDone
import com.novz1221.opencodeapk.Prefs.selectedModel
import com.novz1221.opencodeapk.Ui.style
import org.json.JSONObject
import java.io.File

/** Friendly first-run setup: no Termux, no commands, just API key + mode. */
class OnboardingActivity : Activity() {
    private lateinit var keyEdit: EditText
    private lateinit var urlEdit: EditText
    private lateinit var modeGroup: RadioGroup
    private lateinit var modelSpinner: Spinner
    private lateinit var spinnerValues: MutableList<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        loadState()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 30), Ui.dp(this@OnboardingActivity, 22), Ui.dp(this@OnboardingActivity, 36))
        }
        root.addView(TextView(this).style(24f, getColor(R.color.accent_strong), bold = true).apply {
            text = "OpenCode"
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 6) }
        })
        root.addView(TextView(this).style(14f, getColor(R.color.ok)).apply {
            text = "AI coding assistant • langsung di HP, tanpa Termux"
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 16) }
        })
        root.addView(TextView(this).style(13f, getColor(R.color.muted)).apply {
            text = "Selamat datang! Cuma 2 langkah untuk mulai:\n" +
                "① Tempel API key provider kamu\n" +
                "② Pilih Connect Mode (Low / Medium / High)\n\n" +
                "Semua berjalan lokal di aplikasi ini — ringan, tanpa WebView, dan notifikasi saat tugas selesai."
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 20) }
        })

        root.addView(label("1. API Key & Provider"))
        urlEdit = EditText(this).apply {
            hint = "https://api.xingchiapi.com/v1"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 10), Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 8) }
        }
        keyEdit = EditText(this).apply {
            hint = "Tempel API key di sini (sk-…)"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 10), Ui.dp(this@OnboardingActivity, 12), Ui.dp(this@OnboardingActivity, 10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 6) }
        }
        root.addView(TextView(this).style(11.5f, getColor(R.color.muted)).apply { text = "Base URL (OpenAI-compatible)" })
        root.addView(urlEdit)
        root.addView(TextView(this).style(11.5f, getColor(R.color.muted)).apply {
            text = "API Key"
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 6) }
        })
        root.addView(keyEdit)
        root.addView(TextView(this).style(11f, getColor(R.color.muted)).apply {
            text = "API key hanya disimpan di perangkat ini (SharedPreferences), tidak pernah masuk ke repo."
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 12) }
        })

        root.addView(label("2. Connect Mode & Model"))
        modeGroup = RadioGroup(this).apply { orientation = LinearLayout.VERTICAL }
        val ids = mapOf(
            Prefs.MODE_LOW to View.generateViewId(),
            Prefs.MODE_MEDIUM to View.generateViewId(),
            Prefs.MODE_HIGH to View.generateViewId()
        )
        Prefs.PRESETS.forEach { (key, preset) ->
            modeGroup.addView(RadioButton(this).apply {
                this.id = ids.getValue(key)
                text = "${preset.label} — ${preset.description}"
                setTextColor(getColor(R.color.accent))
                buttonTintList = getColorStateList(R.color.ok)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(Ui.dp(this@OnboardingActivity, 4), Ui.dp(this@OnboardingActivity, 6), 0, Ui.dp(this@OnboardingActivity, 6))
            })
        }
        root.addView(modeGroup)

        spinnerValues = mutableListOf("") + Prefs.MODEL_OPTIONS.toMutableList()
        val labels = spinnerValues.map { if (it.isBlank()) "Ikuti preset Connect Mode" else it }
        modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@OnboardingActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply {
                topMargin = Ui.dp(this@OnboardingActivity, 8)
                bottomMargin = Ui.dp(this@OnboardingActivity, 18)
            }
        }
        root.addView(modelSpinner)

        val startBtn = Button(this).apply {
            text = "Mulai OpenCode  →"
            setTextColor(getColor(R.color.bg))
            setBackgroundColor(getColor(R.color.ok))
            val p = Ui.dp(this@OnboardingActivity, 14)
            setPadding(p, Ui.dp(this@OnboardingActivity, 12), p, Ui.dp(this@OnboardingActivity, 12))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
            setOnClickListener { onStartClicked() }
        }
        root.addView(startBtn)
        root.addView(TextView(this).style(11f, getColor(R.color.muted), gravity = Gravity.CENTER).apply {
            text = "Bisa diubah kapan saja lewat tombol ⚙"
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = Ui.dp(this@OnboardingActivity, 10) }
        })

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun label(text: String): TextView =
        TextView(this).style(15f, getColor(R.color.accent_strong), bold = true).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = Ui.dp(this@OnboardingActivity, 8) }
        }

    private fun loadState() {
        urlEdit.setText(baseURL)
        keyEdit.setText(apiKey)
        val idx = when (connectMode) {
            Prefs.MODE_LOW -> 0
            Prefs.MODE_HIGH -> 2
            else -> 1
        }
        modeGroup.check(modeGroup.getChildAt(idx).id)
        val selected = selectedModel
        val pos = if (selected.isBlank()) 0 else spinnerValues.indexOf(selected).coerceAtLeast(0)
        modelSpinner.setSelection(pos)
    }

    private fun onStartClicked() {
        val key = keyEdit.text.toString().trim()
        val url = urlEdit.text.toString().trim()
        if (key.isBlank()) {
            Toast.makeText(this, "Tempel API key dulu ya", Toast.LENGTH_SHORT).show()
            keyEdit.requestFocus()
            return
        }
        if (url.isBlank() || !url.startsWith("http")) {
            Toast.makeText(this, "Base URL tidak valid", Toast.LENGTH_SHORT).show()
            return
        }
        val idx = (0 until modeGroup.childCount).firstOrNull { modeGroup.getChildAt(it).id == modeGroup.checkedRadioButtonId } ?: 1
        val mode = when (idx) {
            0 -> Prefs.MODE_LOW
            2 -> Prefs.MODE_HIGH
            else -> Prefs.MODE_MEDIUM
        }
        apiKey = key
        baseURL = url
        connectMode = mode
        selectedModel = spinnerValues.getOrNull(modelSpinner.selectedItemPosition).orEmpty()
        onboardingDone = true
        RuntimeManager.applySettings(this)

        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_NOW, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
