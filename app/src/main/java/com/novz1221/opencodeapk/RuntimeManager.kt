package com.novz1221.opencodeapk

import android.content.Context
import android.content.res.AssetManager
import com.novz1221.opencodeapk.Prefs.apiKey
import com.novz1221.opencodeapk.Prefs.baseURL
import com.novz1221.opencodeapk.Prefs.connectMode
import com.novz1221.opencodeapk.Prefs.serverPort
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** Self-contained OpenCode runtime: extracts bundled Bun + OpenCode and manages `opencode serve`. */
object RuntimeManager {
    private const val RUNTIME_VERSION = "2.6.7-a"
    private const val SERVER_START_TIMEOUT_MS = 45_000L

    private var process: Process? = null
    @Volatile
    var password: String = ""
        private set

    private fun runtimeDir(ctx: Context) = File(ctx.filesDir, "runtime")
    private fun root(ctx: Context) = File(ctx.filesDir, "opencode")
    private fun home(ctx: Context) = File(ctx.filesDir, "home")

    fun bunPath(ctx: Context) = File(runtimeDir(ctx), "bun")
    fun indexJs(ctx: Context) = File(root(ctx), "index.js")
    fun configPath(ctx: Context) = File(File(File(home(ctx), ".config"), "opencode"), "opencode.json")
    fun libDir(ctx: Context) = File(runtimeDir(ctx), "lib")

    fun isReady(ctx: Context): Boolean {
        val stamp = File(runtimeDir(ctx), "version.txt")
        return stamp.exists() && stamp.readText().trim() == RUNTIME_VERSION &&
            bunPath(ctx).exists() && indexJs(ctx).exists()
    }

    fun prepare(ctx: Context, onProgress: (String) -> Unit) {
        if (isReady(ctx)) return
        val rt = runtimeDir(ctx)
        rt.mkdirs()
        root(ctx).mkdirs()
        home(ctx).mkdirs()
        onProgress("Menyiapkan runtime OpenCode…")
        extractBun(ctx)
        onProgress("Mengekstrak mesin OpenCode (sekali ini saja)…")
        extractAssetZip(ctx.assets, "opencode.pack", root(ctx))
        val bunfig = File(root(ctx), "bunfig.toml")
        if (!bunfig.exists()) bunfig.writeText("")
        File(rt, "version.txt").writeText(RUNTIME_VERSION)
    }

    private fun extractBun(ctx: Context) {
        val bun = bunPath(ctx)
        ctx.assets.open("runtime/bun").use { input -> copyToFile(input, bun) }
        bun.setExecutable(true, false)
        bun.setReadable(true, false)
        val libs = libDir(ctx)
        val names = ctx.assets.list("runtime/lib") ?: emptyArray()
        if (names.isNotEmpty()) {
            libs.mkdirs()
            for (name in names) {
                val out = File(libs, name)
                ctx.assets.open("runtime/lib/$name").use { copyToFile(it, out) }
                out.setReadable(true, false)
                out.setExecutable(true, false)
                out.setWritable(false, false)
            }
        }
    }

    private fun extractAssetZip(assets: AssetManager, name: String, dest: File) {
        dest.mkdirs()
        ZipInputStream(assets.open(name)).use { zis ->
            var entry = zis.nextEntry
            val buf = ByteArray(32 * 1024)
            while (entry != null) {
                val target = File(dest, entry.name)
                if (!target.canonicalPath.startsWith(dest.canonicalPath + File.separator)) {
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos ->
                        var n: Int
                        while (zis.read(buf).also { n = it } > 0) fos.write(buf, 0, n)
                    }
                    if (target.name.endsWith(".so") || target.name.endsWith(".so.79")) {
                        target.setExecutable(true, false)
                        target.setWritable(false, false)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun copyToFile(input: InputStream, out: File) {
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        FileOutputStream(out).use { fos ->
            val buf = ByteArray(32 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } > 0) fos.write(buf, 0, n)
        }
    }

    /** Writes opencode.json with the provider, model, and current Connect Mode preset. */
    fun writeConfig(
        ctx: Context,
        providerId: String = "xingchi",
        baseURL: String = "https://api.xingchiapi.com/v1",
        apiKey: String = "",
        modelOverride: String? = null,
        connectMode: String = ctx.connectModeSafe()
    ) {
        val preset = Prefs.PRESETS[connectMode] ?: Prefs.PRESETS.getValue(Prefs.MODE_MEDIUM)
        val model = modelOverride ?: preset.model
        val models = JSONObject(String(ctx.assets.open("provider_models.json").readBytes(), Charsets.UTF_8))
        val providers = JSONObject().apply {
            put(providerId, JSONObject().apply {
                put("name", "Xingchi API (OpenAI-compatible)")
                put("package", "@opencode/ai/providers/openai-compatible")
                put("settings", JSONObject().apply {
                    put("baseURL", baseURL)
                    if (apiKey.isNotBlank()) put("apiKey", apiKey)
                    put("timeout", preset.timeoutMs)
                    put("headerTimeout", preset.headerTimeoutMs)
                })
                put("body", JSONObject().put("store", false))
                put("models", models)
            })
        }
        val config = JSONObject().apply {
            put("\$schema", "https://opencode.ai/config.json")
            put("model", model)
            put("providers", providers)
            put("tool_output", JSONObject().put("max_bytes", preset.maxBytes))
            put("update", "disable")
        }
        val out = configPath(ctx)
        out.parentFile?.mkdirs()
        out.writeText(config.toString(2) + "\n")
    }

    private fun Context.connectModeSafe(): String = Prefs.connectMode

    fun applySettings(ctx: Context) {
        writeConfig(
            ctx,
            apiKey = ctx.apiKey,
            baseURL = ctx.baseURL,
            modelOverride = Prefs.effectiveModel(ctx),
            connectMode = ctx.connectMode
        )
    }

    /** Starts `opencode serve` and returns the generated server password, or null on failure. */
    fun startServer(ctx: Context, onLog: (String) -> Unit): String? {
        stopServer()
        val rt = runtimeDir(ctx)
        val libs = libDir(ctx)
        val env = mutableMapOf<String, String>(
            "HOME" to home(ctx).absolutePath,
            "TMPDIR" to ctx.cacheDir.absolutePath,
            "XDG_CONFIG_HOME" to File(home(ctx), ".config").absolutePath,
            "XDG_DATA_HOME" to File(File(home(ctx), ".local"), "share").absolutePath,
            "XDG_CACHE_HOME" to File(home(ctx), ".cache").absolutePath,
            "XDG_STATE_HOME" to File(File(home(ctx), ".local"), "state").absolutePath,
            "BUN_INSTALL_CACHE_DIR" to File(ctx.cacheDir, "bun").absolutePath,
            "OPENCODE_DISABLE_AUTOUPDATE" to "1",
            "OPENCODE_PTY_SOCKET_DIR" to ctx.cacheDir.absolutePath,
            "PATH" to libs.absolutePath + ":" + (System.getenv("PATH") ?: "")
        )
        if (libs.exists()) env["LD_LIBRARY_PATH"] = libs.absolutePath

        val cmd = listOf(
            bunPath(ctx).absolutePath,
            "--smol", "--no-install", "--no-env-file", "--no-warnings",
            "--config=${File(root(ctx), "bunfig.toml").absolutePath}",
            "--user-agent=opencode/android/2.6.7",
            indexJs(ctx).absolutePath,
            "serve", "--hostname", "127.0.0.1", "--port", ctx.serverPort.toString()
        )
        val latch = CountDownLatch(1)
        val found = arrayOf<String?>(null)
        val builder = ProcessBuilder(cmd).directory(root(ctx)).redirectErrorStream(true)
        builder.environment().putAll(env)
        try {
            process = builder.start()
        } catch (e: Exception) {
            onLog("Gagal menjalankan Bun: ${e.message}")
            return null
        }
        val p = process ?: return null
        Thread({
            try {
                BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val text = line ?: continue
                        onLog(text.take(300))
                        if (text.startsWith("server password ")) {
                            found[0] = text.removePrefix("server password ").trim()
                            password = found[0]!!
                            latch.countDown()
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                latch.countDown()
            }
        }, "OpenCodeServerReader").start()

        latch.await(SERVER_START_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        return found[0]
    }

    fun stopServer() {
        process?.let { p ->
            try { p.destroy() } catch (_: Exception) {}
            try { p.waitFor(2, TimeUnit.SECONDS) } catch (_: Exception) {}
            try { p.destroyForcibly() } catch (_: Exception) {}
        }
        process = null
        password = ""
    }
}
