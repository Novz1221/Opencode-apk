package com.novz1221.opencodeapk

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/** Delegates to the single `pkg` implementation shipped in $PREFIX/bin/pkg. */
object TermuxPkg {
    fun installed(ctx: Context, name: String): Boolean =
        File(File(RuntimeManager.prefix(ctx), ".installed"), name).exists()

    fun install(ctx: Context, name: String, onLog: (String) -> Unit): Boolean {
        RuntimeManager.ensurePkgTool(ctx)
        val pkg = File(File(RuntimeManager.prefix(ctx), "bin"), "pkg")
        if (!pkg.exists()) {
            onLog("pkg tidak ditemukan")
            return false
        }
        val pb = ProcessBuilder(listOf(pkg.absolutePath, "install", name.trim(), "-y"))
            .directory(RuntimeManager.home(ctx))
            .redirectErrorStream(true)
        pb.environment().putAll(RuntimeManager.shellEnv(ctx))
        return try {
            val p = pb.start()
            BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { r ->
                var line: String?
                while (r.readLine().also { line = it } != null) onLog(line ?: "")
            }
            p.waitFor() == 0
        } catch (e: Exception) {
            onLog("Gagal menjalankan pkg: ${e.message}")
            false
        }
    }
}
