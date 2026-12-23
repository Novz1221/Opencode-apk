package com.novz1221.opencodeapk

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.novz1221.opencodeapk.Ui.compact
import com.novz1221.opencodeapk.Ui.dp
import com.novz1221.opencodeapk.Ui.row
import com.novz1221.opencodeapk.Ui.style
import com.novz1221.opencodeapk.Prefs.useShizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream

/** Interactive mini-Termux: pkg install from Termux repo + run git/gh/ripgrep/curl etc. */
class TerminalActivity : Activity() {
    private lateinit var output: TextView
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private var shell: Process? = null
    private var writer: OutputStream? = null
    private val sb = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        startShell()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = android.view.ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
        val bar = row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(dp(this@TerminalActivity, 8), dp(this@TerminalActivity, 4), dp(this@TerminalActivity, 6), dp(this@TerminalActivity, 4))
        }
        bar.addView(TextView(this).style(12f, getColor(R.color.accent_strong), bold = true).apply { text = "Terminal" })
        bar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        bar.addView(Ui.miniButton(this, "⋮").apply { setOnClickListener { showPkgMenu() } })
        bar.addView(Ui.miniButton(this, "✕").apply { setOnClickListener { finish() } })
        root.addView(bar)

        output = TextView(this).style(12f, getColor(R.color.accent)).apply {
            setTextIsSelectable(true)
            setPadding(dp(this@TerminalActivity, 10), dp(this@TerminalActivity, 8), dp(this@TerminalActivity, 10), dp(this@TerminalActivity, 8))
        }
        scroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            addView(output, android.view.ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        root.addView(scroll)

        val inputBar = row(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            setPadding(dp(this@TerminalActivity, 8), dp(this@TerminalActivity, 6), dp(this@TerminalActivity, 8), dp(this@TerminalActivity, 6))
        }
        input = EditText(this).apply {
            hint = "pkg install git / git status / gh auth login…"
            setTextColor(getColor(R.color.accent_strong))
            setHintTextColor(getColor(R.color.muted))
            setBackgroundColor(getColor(R.color.surface_alt))
            setPadding(dp(this@TerminalActivity, 10), dp(this@TerminalActivity, 8), dp(this@TerminalActivity, 10), dp(this@TerminalActivity, 8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { submit(); true } else false
            }
        }
        inputBar.addView(input)
        inputBar.addView(compact(this, "↵").apply { setOnClickListener { submit() } })
        root.addView(inputBar)
        setContentView(root)
    }

    private fun append(text: String) {
        sb.append(text)
        if (sb.length > 40_000) sb.delete(0, sb.length - 40_000)
        runOnUiThread {
            output.text = sb.toString()
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun startShell() {
        append("$ PREFIX=${RuntimeManager.prefix(this).absolutePath}\n")
        append("Ketik 'pkg install <nama>' untuk unduh tool dari repo Termux.\n")
        append("Tool terpasang bisa dijalankan langsung (git, gh, rg, curl).\n\n")
        val pb = ProcessBuilder("/system/bin/sh").directory(RuntimeManager.home(this)).redirectErrorStream(true)
        pb.environment().putAll(RuntimeManager.shellEnv(this))
        try {
            shell = pb.start()
            writer = shell!!.outputStream
            Thread({
                try {
                    BufferedReader(InputStreamReader(shell!!.inputStream, Charsets.UTF_8)).use { r ->
                        var line: String?
                        while (r.readLine().also { line = it } != null) append((line ?: "") + "\n")
                    }
                } catch (_: Exception) {
                }
            }, "TerminalReader").start()
        } catch (e: Exception) {
            append("Gagal membuka shell: ${e.message}\n")
        }
    }

    private fun submit() {
        val cmd = input.text.toString().trim()
        if (cmd.isBlank()) return
        input.setText("")
        append("$ $cmd\n")
        val install = Regex("^(pkg|apt|apt-get)\\s+(install|add)\\s+(.+)$").find(cmd)
        if (install != null) {
            val names = install.groupValues[3].trim().split(Regex("\\s+"))
            Thread {
                names.forEach { name -> TermuxPkg.install(this, name) { append(it + "\n") } }
                append("\n")
            }.start()
            return
        }
        if (cmd == "clear" || cmd == "cls") {
            sb.setLength(0)
            output.text = ""
            return
        }
        if (useShizuku && ShellBridge.isGranted()) {
            Thread {
                val out = ShellBridge.runAsShell(cmd)
                append(out + (if (out.endsWith("\n")) "" else "\n") + "$ ")
            }.start()
            return
        }
        try {
            writer?.write((cmd + "\n").toByteArray(Charsets.UTF_8))
            writer?.flush()
        } catch (e: Exception) {
            append("Gagal menulis ke shell: ${e.message}\n")
        }
    }

    private fun showPkgMenu() {
        val pkgs = arrayOf("git", "ripgrep", "gh", "curl")
        val items = pkgs + if (useShizuku && ShellBridge.isGranted())
            "🔌 Shizuku: AKTIF (ketuk matikan)"
        else "🔌 Shizuku / ADB shell: aktifkan di ⚙"
        android.app.AlertDialog.Builder(this)
            .setTitle("Pasang paket / Shell")
            .setItems(items) { _, which ->
                if (which < pkgs.size) installPackage(pkgs[which])
                else if (ShellBridge.isGranted()) {
                    useShizuku = !useShizuku
                    append("Shell mode: ${if (useShizuku) "Shizuku (ADB/shell UID)" else "app-private"}\n")
                } else {
                    append("Aktifkan Shizuku dulu lewat ⚙ → 🔌 ADB / Shizuku\n")
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun installPackage(name: String) {
        append("$ pkg install $name\n")
        Thread {
            TermuxPkg.install(this, name) { append(it + "\n") }
            append("\n")
        }.start()
    }

    override fun onDestroy() {
        try { writer?.close() } catch (_: Exception) {}
        try { shell?.destroy() } catch (_: Exception) {}
        super.onDestroy()
    }
}
