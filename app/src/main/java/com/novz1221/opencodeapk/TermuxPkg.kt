package com.novz1221.opencodeapk

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.zip.GZIPInputStream

/** Downloads Termux .deb packages and installs them into app-private $PREFIX (usr/). */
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

    private fun libEnv(ctx: Context): Map<String, String> {
        val env = RuntimeManager.shellEnv(ctx).toMutableMap()
        val linkDir = File(ctx.cacheDir, "oc-libs")
        linkDir.mkdirs()
        val targets = mapOf(
            "liblzma.so.5" to "liblzma.so",
            "liblzma.so.5.8.5" to "liblzma.so"
        )
        for ((alias, real) in targets) {
            val src = File(ctx.applicationInfo.nativeLibraryDir, real)
            val link = File(linkDir, alias)
            if (src.exists() && !link.exists()) {
                try { android.system.Os.symlink(src.absolutePath, link.absolutePath) } catch (_: Exception) {}
            }
        }
        env["LD_LIBRARY_PATH"] = linkDir.absolutePath + ":" + (env["LD_LIBRARY_PATH"] ?: "")
        return env
    }

    /** Decompresses data.tar.xz with bundled xz (liblzma) into a plain tar file. */
    private fun decompressXz(ctx: Context, src: File, dst: File, onLog: (String) -> Unit): Boolean {
        val xz = File(ctx.applicationInfo.nativeLibraryDir, "libxz.so")
        if (!xz.exists()) {
            onLog("libxz.so tidak ditemukan")
            return false
        }
        val pb = ProcessBuilder(listOf(xz.absolutePath, "-dc", src.absolutePath))
        pb.environment().putAll(libEnv(ctx))
        val p = pb.start()
        dst.outputStream().use { out ->
            p.inputStream.use { it.copyTo(out) }
        }
        val err = BufferedReader(InputStreamReader(p.errorStream, Charsets.UTF_8)).readText().trim()
        val code = p.waitFor()
        if (code != 0) onLog("xz error (exit $code): ${err.ifBlank { "output: " + dst.readText().take(200) }}")
        return code == 0 && dst.length() > 0
    }

    /** Extracts a standard ustar/GNU tar archive (regular files, dirs, symlinks, long names). */
    private fun extractTar(data: ByteArray, dest: File, onLog: (String) -> Unit): Boolean {
        var pos = 0
        var pendingLongName: String? = null
        dest.mkdirs()
        val root = dest.canonicalPath
        while (pos + 512 <= data.size) {
            val h = data.copyOfRange(pos, pos + 512)
            if (h.all { it == 0.toByte() }) break
            fun field(start: Int, len: Int) = String(h, start, len, Charsets.UTF_8).trimEnd('\u0000', ' ').trim()
            val name = field(0, 100)
            val size = field(124, 12).toLongOrNull(8) ?: 0L
            val type = if (h[156] == 0.toByte()) '0' else h[156].toInt().toChar()
            pos += 512
            val payloadEnd = (pos + size).toInt().coerceAtMost(data.size)
            if (size > 0 && pos < payloadEnd) {
                when (type) {
                    'L' -> pendingLongName = String(data, pos, payloadEnd - pos, Charsets.UTF_8).trimEnd('\u0000')
                    '0' -> {
                        val finalName = pendingLongName ?: name
                        pendingLongName = null
                        val target = File(dest, finalName).canonicalFile
                        if (target.path.startsWith(root)) {
                            target.parentFile?.mkdirs()
                            target.writeBytes(data.copyOfRange(pos, payloadEnd))
                            target.setExecutable(true, false)
                            target.setReadable(true, false)
                        }
                    }
                    '5' -> {
                        val target = File(dest, pendingLongName ?: name).canonicalFile
                        pendingLongName = null
                        if (target.path.startsWith(root)) target.mkdirs()
                    }
                    '2' -> {
                        val target = File(dest, pendingLongName ?: name).canonicalFile
                        val linkTo = field(157, 100)
                        pendingLongName = null
                        if (target.path.startsWith(root) && !target.exists()) {
                            try {
                                target.parentFile?.mkdirs()
                                Files.createSymbolicLink(target.toPath(), java.nio.file.Paths.get(linkTo))
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
            pos += (((size + 511) / 512) * 512).toInt()
        }
        return pos > 512
    }

    fun installed(ctx: Context, name: String): Boolean =
        File(File(RuntimeManager.prefix(ctx), ".installed"), name).exists()

    /** Parses a standard Unix `ar` (.deb) archive and returns the data.tar member. */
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
        val dataTarXz = extractAr(deb, work)
        if (dataTarXz == null) {
            onLog("data.tar tidak ditemukan dalam arsip .deb")
            return false
        }
        val plainTar = File(work, "data.tar")
        val ok = if (dataTarXz.name.endsWith(".xz")) {
            decompressXz(ctx, dataTarXz, plainTar, onLog)
        } else {
            dataTarXz.copyTo(plainTar, overwrite = true)
            true
        }
        if (!ok) {
            onLog("Gagal mengekstrak data.tar")
            return false
        }
        val prefix = RuntimeManager.prefix(ctx)
        prefix.mkdirs()
        if (!extractTar(plainTar.readBytes(), prefix, onLog)) {
            onLog("Gagal membaca isi tar")
            return false
        }
        val marker = File(File(prefix, ".installed"), pkg)
        marker.parentFile?.mkdirs()
        marker.writeText(filename)
        onLog("✓ $pkg terpasang di ${prefix.absolutePath}/bin")
        return true
    }
}
