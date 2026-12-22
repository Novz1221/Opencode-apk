package com.novz1221.opencodeapk

import android.content.Context
import org.json.JSONObject

data class SessionItem(val id: String, val title: String, val updated: Long)
data class ChatMessage(val role: String, val text: String)

/** Typed wrapper over the local OpenCode v2 JSON API (transport handled by Rust). */
object OpenCodeClient {
    fun listSessions(ctx: Context): List<SessionItem> {
        val json = JSONObject(OcNative.api(ctx, "GET", "/api/session"))
        val arr = json.optJSONArray("data") ?: return emptyList()
        val result = mutableListOf<SessionItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            if (id.isBlank()) continue
            val title = obj.optString("title").ifBlank { "Sesi baru" }
            val updated = obj.optJSONObject("time")?.optLong("updated") ?: 0L
            result.add(SessionItem(id, title, updated))
        }
        return result.sortedByDescending { it.updated }
    }

    fun createSession(ctx: Context): SessionItem {
        val created = JSONObject(OcNative.api(ctx, "POST", "/api/session", "{}"))
        val obj = created.optJSONObject("data")
        val id = obj?.optString("id").orEmpty()
        if (id.isBlank()) throw IllegalStateException("Session ID tidak diterima")
        return SessionItem(id, "Sesi baru", System.currentTimeMillis())
    }

    fun deleteSession(ctx: Context, id: String) {
        OcNative.api(ctx, "DELETE", "/api/session/$id")
    }

    fun setModel(ctx: Context, sessionId: String, model: String) {
        val body = JSONObject().put("model", model).toString()
        OcNative.api(ctx, "POST", "/api/session/$sessionId/model", body)
    }

    fun sendPrompt(ctx: Context, sessionId: String, text: String) {
        val body = JSONObject().put("text", text).toString()
        OcNative.api(ctx, "POST", "/api/session/$sessionId/prompt", body)
    }

    fun messages(ctx: Context, sessionId: String): List<ChatMessage> {
        val json = JSONObject(OcNative.api(ctx, "GET", "/api/session/$sessionId/message"))
        val arr = json.optJSONArray("data") ?: return emptyList()
        val result = mutableListOf<ChatMessage>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            when (obj.optString("type")) {
                "user" -> {
                    val text = obj.optString("text").trim()
                    if (text.isNotBlank()) result.add(ChatMessage("user", text))
                }
                "assistant" -> {
                    val content = obj.optJSONArray("content") ?: continue
                    val sb = StringBuilder()
                    for (j in 0 until content.length()) {
                        val part = content.optJSONObject(j) ?: continue
                        if (part.optString("type") == "text") {
                            sb.append(part.optString("text"))
                        }
                    }
                    val text = sb.toString().trim()
                    if (text.isNotBlank()) result.add(ChatMessage("assistant", text))
                }
            }
        }
        return result
    }
}
