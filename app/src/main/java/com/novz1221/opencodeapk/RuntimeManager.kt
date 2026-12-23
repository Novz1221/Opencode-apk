package com.novz1221.opencodeapk

import android.content.Context
import android.content.res.AssetManager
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

/** Self-contained OpenCode runtime: bundled Bun in nativeLibraryDir + extracted JS bundle. */
object RuntimeManager {
    private const val RUNTIME_VERSION = "2.6.7-d"
    private const val SERVER_START_TIMEOUT_MS = 45_000L
    const val FIXED_PASSWORD = "opencode-apk-local"

    private var process: Process? = null
    @Volatile
    var password: String = ""
        private set

    private fun runtimeDir(ctx: Context) = File(ctx.filesDir, "runtime")
    private fun root(ctx: Context) = File(ctx.filesDir, "opencode")
    fun home(ctx: Context) = File(ctx.filesDir, "home")

    /** Bun is packaged as libbun.so in nativeLibraryDir so Android allows execve(). */
    fun bunPath(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libbun.so")
    fun indexJs(ctx: Context) = File(root(ctx), "index.js")
    fun configPath(ctx: Context) = File(File(File(home(ctx), ".config"), "opencode"), "opencode.json")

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
        onProgress("Mengekstrak mesin OpenCode (sekali ini saja)…")
        extractAssetZip(ctx.assets, "opencode.pack", root(ctx))
        val bunfig = File(root(ctx), "bunfig.toml")
        if (!bunfig.exists()) bunfig.writeText("")
        ensurePkgTool(ctx)
        File(rt, "version.txt").writeText(RUNTIME_VERSION)
    }

    /** Installs a `pkg` command and AGENTS.md so OpenCode can install tools on its own. */
    private fun ensurePkgTool(ctx: Context) {
        val prefix = prefix(ctx)
        val bin = File(prefix, "bin")
        val lib = File(prefix, "lib")
        val home = home(ctx)
        bin.mkdirs(); lib.mkdirs(); home.mkdirs()
        val bun = bunPath(ctx).absolutePath
        val xzBin = File(ctx.applicationInfo.nativeLibraryDir, "libxz.so").absolutePath
        val wrapper = File(bin, "pkg")
        wrapper.writeText(
            "#!/system/bin/sh\n" +
            "export OPENCODE_XZ=\"$xzBin\"\n" +
            "exec \"$bun\" --smol --no-install --no-env-file --no-warnings \"${File(lib, "opencode-pkg.js").absolutePath}\" \"\$@\"\n"
        )
        wrapper.setExecutable(true, false)
        File(lib, "opencode-pkg.js").writeText(PKG_JS)
        File(home, "AGENTS.md").writeText(
            "# OpenCode Android Environment\n" +
            "- Runtime: Bun + official OpenCode with free `opencode/*` models (no API key needed).\n" +
            "- PREFIX=${prefix.absolutePath}; PATH includes \$PREFIX/bin.\n" +
            "- To install CLI tools from the Termux repository, run `pkg install <package>`.\n" +
            "  Examples: `pkg install git`, `pkg install gh`, `pkg install ripgrep`, `pkg install curl`.\n" +
            "- After installing, run the binary directly (`git`, `gh`, `rg`, `curl`).\n" +
            "- For GitHub login: `pkg install gh` then `gh auth login`.\n" +
            "- `pkg` is already on PATH; do not search the filesystem for apt/dpkg/termux.\n"
        )
    }

    private const val PKG_JS = """
const REPO = "https://packages.termux.org/apt/termux-main";
const PREFIX = process.env.PREFIX;
const BB = process.env.OPENCODE_BUSYBOX;
const TMP = process.env.TMPDIR || "/data/local/tmp";
const action = process.argv[2];
const name = process.argv[3];
if (!name || !/^[a-z0-9+._-]+$/.test(name)) {
  console.error("usage: pkg install <package>"); process.exit(1);
}
if (action !== "install" && action !== "add") {
  console.error("pkg: supported command is 'install <package>'"); process.exit(1);
}
const dec = new TextDecoder();
async function main() {
  console.log("Mencari " + name + " di repo Termux...");
  const idx = await fetch(REPO + "/dists/stable/main/binary-aarch64/Packages.gz");
  if (!idx.ok) throw new Error("Gagal mengambil index repo: HTTP " + idx.status);
  const text = dec.decode(Bun.gunzipSync(new Uint8Array(await idx.arrayBuffer())));
  const block = text.split("\n\n").find(b => new RegExp("^Package: " + name + "$", "m").test(b));
  const file = block && block.match(/^Filename: (.+)$/m)?.[1];
  if (!file) throw new Error("Paket '" + name + "' tidak ditemukan");
  const work = TMP + "/oc-pkg-" + name;
  require("fs").mkdirSync(work, { recursive: true });
  const deb = work + "/" + name + ".deb";
  console.log("Mengunduh " + REPO + "/" + file);
  const res = await fetch(REPO + "/" + file);
  if (!res.ok) throw new Error("Gagal mengunduh: HTTP " + res.status);
  await Bun.write(deb, await res.arrayBuffer());
  console.log("Mengekstrak " + name + "...");
  const fs = require("fs");
  const u8 = new Uint8Array(await Bun.file(deb).arrayBuffer());
  if (dec.decode(u8.subarray(0, 8)) !== "!<arch>\n") throw new Error("Arsip .deb tidak valid");
  let pos = 8, tar = null;
  while (pos + 60 <= u8.length) {
    const h = dec.decode(u8.subarray(pos, pos + 60));
    if (h.slice(58, 60) !== "`\n") break;
    const entry = h.slice(0, 16).trim().replace(/\/$/, "");
    const size = parseInt(h.slice(48, 58).trim(), 10);
    const start = pos + 60;
    if (isNaN(size) || start + size > u8.length) break;
    if (entry.startsWith("data.tar")) {
      tar = work + "/" + entry;
      await Bun.write(tar, u8.subarray(start, start + size));
    }
    pos = start + size + (size % 2);
  }
  if (!tar) throw new Error("data.tar tidak ditemukan");
  let rawTar;
  if (tar.endsWith(".xz")) {
    const xz = process.env.OPENCODE_XZ;
    const p = Bun.spawnSync([xz, "-dc", work + "/" + tar], { env: process.env });
    if (p.exitCode !== 0) throw new Error(dec.decode(p.stderr || p.stdout));
    rawTar = p.stdout;
  } else {
    rawTar = new Uint8Array(fs.readFileSync(work + "/" + tar));
  }
  const root = require("path").resolve(PREFIX);
  let pos = 0, longName = null;
  const field = (u, s, l) => dec.decode(u.subarray(s, s + l)).replace(/\0.*$/, "").trim();
  const octal = (u, s, l) => parseInt(field(u, s, l), 8) || 0;
  while (pos + 512 <= rawTar.length) {
    const h = rawTar.subarray(pos, pos + 512);
    if (h.every(v => v === 0)) break;
    const fname = field(h, 0, 100);
    const size = octal(h, 124, 12);
    const type = h[156] === 0 ? "0" : String.fromCharCode(h[156]);
    pos += 512;
    const end = Math.min(pos + size, rawTar.length);
    if (size > 0 && pos < end) {
      if (type === "L") longName = dec.decode(rawTar.subarray(pos, end)).replace(/\0.*$/, "").trim();
      else {
        const finalName = longName || fname;
        longName = null;
        const dest = require("path").resolve(PREFIX, finalName);
        if (dest.startsWith(root)) {
          if (type === "5") fs.mkdirSync(dest, { recursive: true });
          else if (type === "0") {
            fs.mkdirSync(require("path").dirname(dest), { recursive: true });
            fs.writeFileSync(dest, rawTar.subarray(pos, end));
            fs.chmodSync(dest, 0o755);
          } else if (type === "2") {
            const link = field(h, 157, 100);
            try {
              fs.mkdirSync(require("path").dirname(dest), { recursive: true });
              if (!fs.existsSync(dest)) fs.symlinkSync(link, dest);
            } catch (e) {}
          }
        }
      }
    }
    pos += Math.ceil(size / 512) * 512;
  }
  console.log("OK: " + name + " terpasang di " + PREFIX + "/bin");
}
main().catch(e => { console.error("pkg: " + e.message); process.exit(1); });
"""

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
                    if (target.name.endsWith(".so") || target.name.contains(".so.")) {
                        target.setExecutable(true, false)
                        target.setWritable(false, false)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    /** Writes opencode.json using official OpenCode free models only (no API key / custom provider). */
    fun writeConfig(
        ctx: Context,
        modelOverride: String? = null,
        connectMode: String = ctx.connectMode
    ) {
        val preset = Prefs.PRESETS[connectMode] ?: Prefs.PRESETS.getValue(Prefs.MODE_MEDIUM)
        val config = JSONObject().apply {
            put("\$schema", "https://opencode.ai/config.json")
            val model = modelOverride ?: preset.model
            if (model.isNotBlank() && model != Prefs.DEFAULT_MODEL) put("model", model)
            put("tool_output", JSONObject().put("max_bytes", preset.maxBytes))
            put("update", "disable")
        }
        val out = configPath(ctx)
        out.parentFile?.mkdirs()
        out.writeText(config.toString(2) + "\n")
    }

    fun applySettings(ctx: Context) {
        writeConfig(
            ctx,
            modelOverride = Prefs.effectiveModel(ctx),
            connectMode = ctx.connectMode
        )
        // Disable OpenCode's auto-started shared background service: this app runs
        // `opencode serve` explicitly, and the auto-spawn fails inside Android's sandbox.
        val svc = File(File(home(ctx), ".config"), "opencode")
        svc.mkdirs()
        val svcFile = File(svc, "service.json")
        val obj = try {
            if (svcFile.exists()) JSONObject(svcFile.readText()) else JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }
        obj.put("disabled", true)
        svcFile.writeText(obj.toString(2) + "\n")
    }

    fun prefix(ctx: Context) = File(ctx.filesDir, "usr")

    fun shellEnv(ctx: Context): Map<String, String> {
        val lib = ctx.applicationInfo.nativeLibraryDir
        val prefix = prefix(ctx)
        val bin = File(prefix, "bin")
        val usrLib = File(prefix, "lib")
        return mapOf(
            "HOME" to home(ctx).absolutePath,
            "PREFIX" to prefix.absolutePath,
            "TMPDIR" to ctx.cacheDir.absolutePath,
            "XDG_CONFIG_HOME" to File(home(ctx), ".config").absolutePath,
            "XDG_DATA_HOME" to File(File(home(ctx), ".local"), "share").absolutePath,
            "XDG_CACHE_HOME" to File(home(ctx), ".cache").absolutePath,
            "XDG_STATE_HOME" to File(File(home(ctx), ".local"), "state").absolutePath,
            "BUN_INSTALL_CACHE_DIR" to File(ctx.cacheDir, "bun").absolutePath,
            "OPENCODE_DISABLE_AUTOUPDATE" to "1",
            "OPENCODE_PASSWORD" to FIXED_PASSWORD,
            "OPENCODE_PTY_SOCKET_DIR" to ctx.cacheDir.absolutePath,
            "TERM" to "xterm-256color",
            "OPENCODE_XZ" to File(lib, "libxz.so").absolutePath,
            "PATH" to bin.absolutePath + ":" + lib + ":" + (System.getenv("PATH") ?: ""),
            "LD_LIBRARY_PATH" to ensureLibAliases(ctx) + ":" + usrLib.absolutePath + ":" + lib
        )
    }

    /** Provides SONAME aliases (liblzma.so.5) that Android's APK packager does not keep. */
    private fun ensureLibAliases(ctx: Context): String {
        val dir = File(ctx.cacheDir, "oc-libs")
        dir.mkdirs()
        val real = File(ctx.applicationInfo.nativeLibraryDir, "liblzma.so")
        for (alias in listOf("liblzma.so.5", "liblzma.so.5.8.5")) {
            val link = File(dir, alias)
            if (real.exists() && !link.exists()) {
                try { android.system.Os.symlink(real.absolutePath, link.absolutePath) } catch (_: Exception) {}
            }
        }
        return dir.absolutePath
    }
    private fun env(ctx: Context) = shellEnv(ctx)

    private fun baseCommand(ctx: Context): List<String> = listOf(
        bunPath(ctx).absolutePath,
        "--smol", "--no-install", "--no-env-file", "--no-warnings",
        "--config=${File(root(ctx), "bunfig.toml").absolutePath}",
        "--user-agent=opencode/android/2.6.7",
        indexJs(ctx).absolutePath
    )

    /** Starts `opencode serve` and returns the generated server password, or null on failure. */
    fun startServer(ctx: Context, onLog: (String) -> Unit): String? {
        stopServer()
        val cmd = baseCommand(ctx) + listOf(
            "serve", "--hostname", "127.0.0.1", "--port", ctx.serverPort.toString()
        )
        val latch = CountDownLatch(1)
        val found = arrayOf<String?>(null)
        val builder = ProcessBuilder(cmd).directory(root(ctx)).redirectErrorStream(true)
        builder.environment().putAll(env(ctx))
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
                        } else if (text.contains("server listening on") && found[0] == null) {
                            // With OPENCODE_PASSWORD set, server does not print a generated password.
                            found[0] = FIXED_PASSWORD
                            password = FIXED_PASSWORD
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
