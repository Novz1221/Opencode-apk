package com.novz1221.opencodeapk

import android.content.Context
import com.novz1221.opencodeapk.Prefs.serverHost
import com.novz1221.opencodeapk.Prefs.serverPassword
import com.novz1221.opencodeapk.Prefs.serverPort

/** Thin Kotlin wrapper around the Rust `libocnative.so` bridge. */
object OcNative {
    init {
        System.loadLibrary("ocnative")
    }

    private external fun checkServer(host: ByteArray, port: Int, password: ByteArray): Boolean
    private external fun activeSessions(host: ByteArray, port: Int, password: ByteArray): String
    private external fun sessionTitle(host: ByteArray, port: Int, password: ByteArray, id: ByteArray): String
    private external fun parsePassword(input: ByteArray): String

    fun isServerOnline(ctx: Context): Boolean {
        if (ctx.serverPassword.isBlank()) return false
        return checkServer(ctx.serverHost.toByteArray(), ctx.serverPort, ctx.serverPassword.toByteArray())
    }

    /** Returns active session IDs; throws when the server cannot be reached. */
    fun activeSessions(ctx: Context): Set<String> {
        val raw = activeSessions(ctx.serverHost.toByteArray(), ctx.serverPort, ctx.serverPassword.toByteArray())
        if (raw == "ERR") throw IllegalStateException("Server belum merespons")
        return raw.split(',').filter { it.isNotBlank() }.toSet()
    }

    fun sessionTitle(ctx: Context, id: String): String =
        sessionTitle(
            ctx.serverHost.toByteArray(),
            ctx.serverPort,
            ctx.serverPassword.toByteArray(),
            id.toByteArray()
        )

    fun extractPassword(output: String): String = parsePassword(output.toByteArray(Charsets.UTF_8))
}
