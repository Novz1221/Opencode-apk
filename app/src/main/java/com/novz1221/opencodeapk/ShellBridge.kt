package com.novz1221.opencodeapk

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/** Optional Shizuku (ADB/shell) bridge — similar privilege level to Shizuku/Brevent. */
object ShellBridge {
    fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun isGranted(): Boolean = try {
        binderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun requestPermission(requestCode: Int) {
        if (binderAlive() && !isGranted()) {
            try { Shizuku.requestPermission(requestCode) } catch (_: Throwable) {}
        }
    }

    fun statusText(ctx: android.content.Context): String = when {
        isGranted() -> "Shizuku: aktif ✓ (shell/ADB UID, v${safeVersion()})"
        binderAlive() -> "Shizuku: Running, tapi izin belum diberikan — buka Shizuku → Aplikasi → izinkan OpenCode APK"
        else -> "Shizuku: binder belum terhubung (pingBinder=false). Kalau Shizuku sudah Running, force-stop & buka ulang APK ini."
    }

    private fun safeVersion(): Int = try { Shizuku.getVersion() } catch (_: Throwable) { -1 }

    /** Runs a command with shell (ADB) UID when Shizuku is authorized. */
    fun runAsShell(cmd: String, timeoutMs: Long = 20_000): String {
        if (!isGranted()) return "Shizuku belum diizinkan"
        return try {
            // In Shizuku API 13.1.5 newProcess is hidden/private; call via reflection.
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
            )
            method.isAccessible = true
            val p = method.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            val stdout = BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { r ->
                val sb = StringBuilder()
                var line: String?
                while (r.readLine().also { line = it } != null) sb.append(line).append('\n')
                sb.toString()
            }
            val stderr = BufferedReader(InputStreamReader(p.errorStream, Charsets.UTF_8)).readText()
            p.waitFor()
            (stdout + stderr).ifBlank { "(selesai, exit ${p.exitValue()})" }
        } catch (e: Exception) {
            "Shizuku error: ${e.message}"
        }
    }
}
