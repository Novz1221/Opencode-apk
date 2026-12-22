package com.novz1221.opencodeapk

import android.content.Context
import com.novz1221.opencodeapk.Prefs.serverHost
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort

/** Thin Kotlin wrapper around the Rust `libocnative.so` bridge. */
object OcNative {
    private const val ERR = "__OC_ERR__"

    init {
        System.loadLibrary("ocnative")
    }

    // Names must match JNI exports in rust/ocnative/src/lib.rs exactly.
    private external fun ocCheckServer(host: ByteArray, port: Int, password: ByteArray): Boolean
    private external fun ocRequest(
        host: ByteArray, port: Int, password: ByteArray,
        method: ByteArray, path: ByteArray, body: ByteArray
    ): String
    private external fun ocActiveSessions(host: ByteArray, port: Int, password: ByteArray): String
    private external fun ocSessionTitle(
        host: ByteArray, port: Int, password: ByteArray, id: ByteArray
    ): String
    private external fun ocParsePassword(input: ByteArray): String

    fun isServerOnline(ctx: Context): Boolean {
        if (ctx.serverPassword.isBlank()) return false
        return ocCheckServer(ctx.serverHost.toByteArray(), ctx.serverPort, ctx.serverPassword.toByteArray())
    }

    /** Calls the local OpenCode v2 API; returns raw JSON, throws on HTTP/network failure. */
    fun api(ctx: Context, method: String, path: String, body: String = ""): String {
        val raw = ocRequest(
            ctx.serverHost.toByteArray(),
            ctx.serverPort,
            ctx.serverPassword.toByteArray(),
            method.toByteArray(Charsets.UTF_8),
            path.toByteArray(Charsets.UTF_8),
            body.toByteArray(Charsets.UTF_8)
        )
        if (raw == ERR) throw IllegalStateException("Gagal menghubungi OpenCode ($method $path)")
        return raw
    }

    /** Returns active session IDs; throws when the server cannot be reached. */
    fun activeSessions(ctx: Context): Set<String> {
        val raw = ocActiveSessions(ctx.serverHost.toByteArray(), ctx.serverPort, ctx.serverPassword.toByteArray())
        if (raw == "ERR") throw IllegalStateException("Server belum merespons")
        return raw.split(',').filter { it.isNotBlank() }.toSet()
    }

    fun sessionTitle(ctx: Context, id: String): String =
        ocSessionTitle(
            ctx.serverHost.toByteArray(),
            ctx.serverPort,
            ctx.serverPassword.toByteArray(),
            id.toByteArray()
        )

    fun extractPassword(output: String): String = ocParsePassword(output.toByteArray(Charsets.UTF_8))
}
