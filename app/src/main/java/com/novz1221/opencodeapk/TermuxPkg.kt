package com.novz1221.opencodeapk

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** Downloads & extracts Termux .deb packages into app-private $PREFIX (usr/) using bundled busybox. */
object TermuxPkg {
    private const val REPO = "https://packages.termux.org/apt/termux-main"
    private const val INDEX_URL = "$REPO/dists/stable/main/binary-aarch64/Packages.gz"

    private fun http(url: String): java.io.InputStream {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        return conn.inputStream
    }

    private fun findPackage(name: String): String? {
        BufferedReader(InputStreamReader(GZIPInputStream(http(INDEX_URL)), Charsets.UTF_8)).use { reader ->
            var block = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.isBlank()) {
                    if (block.toString().contains("^Package: $name$".toRegex(RegexOption.MULTILINE))) {
                        return block.toString().lineSequence()
                            .firstOrNull { it.startsWith("Filename: ") }
                            ?.removePrefix("Filename: ")?.trim()
                    }
                    block.setLength(0)
                } else {
                    block.append(line).append('\n')
                }
            }
        }
        return null
    }

    private fun runBusybox(ctx: Context, args: List<String>, workDir: File, onLog: (String) -> Unit): Boolean {
        val bb = File(ctx.applicationInfo.nativeLibraryDir, "libbusybox.so")
        val cmd = listOf(bb.absolutePath) + args
        val pb = ProcessBuilder(cmd).directory(workDir).redirectErrorStream(true)
        val env = RuntimeManager.shellEnv(ctx).toMutableMap()
        // Termux's busybox declares DT_NEEDED libbusybox.so.1.38.0. Provide that
        // soname even if the APK packager dropped the ".so.1.38.0" alias.
        val linkDir = File(ctx.cacheDir, "bb-lib")
        linkDir.mkdirs()
        val alias = File(linkDir, "libbusybox.so.1.38.0")
        val target = File(ctx.applicationInfo.nativeLibraryDir, "libbusybox.so")
        if (!alias.exists()) {
            try { android.system.Os.symlink(target.absolutePath, alias.absolutePath) } catch (_: Exception) {}
        }
        env["LD_LIBRARY_PATH"] = linkDir.absolutePath + ":" + (env["LD_LIBRARY_PATH"] ?: "")
        pb.environment().putAll(env)
        val p = pb.start()
        BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { r ->
            var line: String?
            while (r.readLine().also { line = it } != null) onLog(line ?: "")
        }
        return p.waitFor() == 0
    }

    /** Parses a standard Unix `ar` (.deb) archive without depending on busybox ar. */
    private fun extractAr(deb: File, work: File): File? {
        val bytes = deb.readBytes()
        if (bytes.size < 8 || !bytes.copyOfRange(0, 8).contentEquals("!<arch>\n".toByteArray())) return null
        var pos = 8
        var found: File? = null
        while (pos + 60 <= bytes.size) {
            val header = String(bytes, pos, 60, Charsets.US_ASCII)
            if (header.substring(58, 60) != "`\n") return found
            val name = header.substring(0, 16).trim().trimEnd('/')
            val size = header.substring(48, 58).trim().toIntOrNull() ?: return found
            val start = pos + 60
            if (start + size > bytes.size) return found
            if (name.startsWith("data.tar")) {
                val out = File(work, name)
                out.writeBytes(bytes.copyOfRange(start, start + size))
                found = out
            }
            pos = start + size + (size % 2)
        }
        return found
    }

    fun installed(ctx: Context, name: String): Boolean {
        val marker = File(ctx.filesDir, "usr/.installed/$name")
        return marker.exists()
    }

    /** Installs a Termux package by name (e.g. git, ripgrep, gh, curl). */
    fun install(ctx: Context, name: String, onLog: (String) -> Unit): Boolean {
        val pkg = name.trim().lowercase()
        if (!Regex("^[a-z0-9+._-]+$").matches(pkg)) {
            onLog("Nama paket tidak valid: $name")
            return false
        }
        onLog("Mencari $pkg di repo Termux…")
        val filename = try {
            findPackage(pkg)
        } catch (e: Exception) {
            onLog("Gagal mengambil index repo: ${e.message}")
            return false
        }
        if (filename == null) {
            onLog("Paket '$pkg' tidak ditemukan di repo Termux")
            return false
        }
        val work = File(ctx.cacheDir, "deb_$pkg")
        work.mkdirs()
        val deb = File(work, "$pkg.deb")
        onLog("Mengunduh $REPO/$filename …")
        try {
            http("$REPO/$filename").use { input -> deb.outputStream().use { it.write(input.readBytes()) } }
        } catch (e: Exception) {
            onLog("Gagal mengunduh: ${e.message}")
            return false
        }
        onLog("Mengekstrak $pkg …")
        val dataTar = extractAr(deb, work)
        if (dataTar == null) {
            onLog("data.tar tidak ditemukan dalam arsip .deb")
            return false
        }
        val prefix = RuntimeManager.prefix(ctx)
        prefix.mkdirs()
        val flag = when {
            dataTar.name.endsWith(".xz") -> "-xJf"
            dataTar.name.endsWith(".zst") -> "-x--zstd -f"
            dataTar.name.endsWith(".gz") -> "-xzf"
            else -> "-xf"
        }
        val args = if (flag.contains(' ')) {
            listOf("tar", "-x", "--zstd", "-f", dataTar.absolutePath, "-C", prefix.absolutePath)
        } else {
            listOf("tar", flag, dataTar.absolutePath, "-C", prefix.absolutePath)
        }
        if (!runBusybox(ctx, args, work, onLog)) {
            onLog("Gagal mengekstrak data.tar")
            return false
        }
        File(prefix, "bin").listFiles()?.forEach { it.setExecutable(true, false) }
        File(prefix, "lib").listFiles()?.forEach { it.setReadable(true, false) }
        val marker = File(File(prefix, ".installed"), pkg)
        marker.parentFile?.mkdirs()
        marker.writeText(filename)
        onLog("✓ $pkg terpasang di ${prefix.absolutePath}/bin")
        return true
    }
}
