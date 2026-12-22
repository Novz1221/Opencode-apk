package com.novz1221.opencodeapk

import android.content.Context
import android.util.Base64
import com.novz1221.opencodeapk.Prefs.serverPassword
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.json.JSONObject

object OpenCodeApi {
    private val executor = Executors.newCachedThreadPool()

    fun <T> async(call: Callable<T>, callback: (Result<T>) -> Unit) {
        executor.submit {
            try {
                callback(Result.success(call.call()))
            } catch (e: Exception) {
                callback(Result.failure(e))
            }
        }
    }

    private fun get(ctx: Context, path: String, connectTimeout: Int = 2000, readTimeout: Int = 3000): String {
        val url = URL(Prefs.baseUrl(ctx) + path)
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = connectTimeout
        conn.readTimeout = readTimeout
        conn.instanceFollowRedirects = false
        val password = ctx.serverPassword
        require(password.isNotBlank()) { "Password server belum tersedia" }
        val credentials = Base64.encodeToString("opencode:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        conn.setRequestProperty("Authorization", "Basic $credentials")
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) sb.append(line)
                sb.toString()
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP $code: ${body.take(200)}")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun serverInfo(ctx: Context): JSONObject = JSONObject(get(ctx, "/api/info"))

    /** Session IDs currently running a task. */
    fun activeSessions(ctx: Context): Set<String> {
        val json = JSONObject(get(ctx, "/api/session/active"))
        val data = json.optJSONObject("data") ?: return emptySet()
        return (0 until data.length()).map { data.names().getString(it) }.toSet()
    }

    fun sessionTitle(ctx: Context, sessionId: String): String? = try {
        val json = JSONObject(get(ctx, "/api/session/$sessionId", 1500, 2000))
        json.optString("title").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}
