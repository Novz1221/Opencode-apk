package com.novz1221.opencodeapk

import android.content.Context

object Prefs {
    private const val NAME = "opencode_apk_prefs"
    const val MODE_LOW = "low"
    const val MODE_MEDIUM = "medium"
    const val MODE_HIGH = "high"
    const val CUSTOM_MODEL = "__custom__"
    const val DEFAULT_MODEL = "__default__"

    data class Preset(
        val id: String,
        val label: String,
        val model: String,
        val timeoutMs: Int,
        val headerTimeoutMs: Int,
        val maxBytes: Int,
        val description: String
    )

    val PRESETS = linkedMapOf(
        MODE_LOW to Preset(
            MODE_LOW, "Low", "xingchi/gpt-5.4-mini",
            60_000, 30_000, 16_384,
            "Model ringan & cepat • timeout 60 dtk • output 16 KB"
        ),
        MODE_MEDIUM to Preset(
            MODE_MEDIUM, "Medium", "xingchi/gpt-6.1-sol",
            180_000, 90_000, 51_200,
            "Seimbang • timeout 180 dtk • output 50 KB"
        ),
        MODE_HIGH to Preset(
            MODE_HIGH, "High", "xingchi/gpt-6.3-astra",
            600_000, 300_000, 102_400,
            "Paling kuat • timeout 600 dtk • output 100 KB"
        )
    )

    val MODEL_OPTIONS = listOf(
        "xingchi/gpt-6.3-astra",
        "xingchi/gpt-6.2-sol",
        "xingchi/gpt-6.2-astra",
        "xingchi/gpt-6.1-terra",
        "xingchi/gpt-6.1-sol",
        "xingchi/gpt-6-sol",
        "xingchi/gpt-6",
        "xingchi/gpt-6-astra",
        "xingchi/gpt-5.6-sol",
        "xingchi/gpt-5.6-terra",
        "xingchi/gpt-5.6-luna",
        "xingchi/gpt-6-luna",
        "xingchi/gpt-5.5",
        "xingchi/gpt-5.4",
        "xingchi/gpt-5.4-mini",
        "xingchi/gpt-5.3-codex-spark",
        "xingchi/codex-mini-latest"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var Context.serverHost: String
        get() = prefs(this).getString("host", "127.0.0.1") ?: "127.0.0.1"
        set(value) = prefs(this).edit().putString("host", value).apply()

    var Context.serverPort: Int
        get() = prefs(this).getInt("port", 4096)
        set(value) = prefs(this).edit().putInt("port", value).apply()

    var Context.serverPassword: String
        get() = prefs(this).getString("password", "") ?: ""
        set(value) = prefs(this).edit().putString("password", value).apply()

    var Context.connectMode: String
        get() = prefs(this).getString("connect_mode", MODE_MEDIUM) ?: MODE_MEDIUM
        set(value) = prefs(this).edit().putString("connect_mode", value).apply()

    var Context.selectedModel: String
        get() = prefs(this).getString("model", "") ?: ""
        set(value) = prefs(this).edit().putString("model", value).apply()

    var Context.notificationsEnabled: Boolean
        get() = prefs(this).getBoolean("notify_done", true)
        set(value) = prefs(this).edit().putBoolean("notify_done", value).apply()

    var Context.autoStart: Boolean
        get() = prefs(this).getBoolean("auto_start", true)
        set(value) = prefs(this).edit().putBoolean("auto_start", value).apply()

    var Context.apiKey: String
        get() = prefs(this).getString("api_key", "") ?: ""
        set(value) = prefs(this).edit().putString("api_key", value).apply()

    var Context.baseURL: String
        get() = prefs(this).getString("base_url", "https://api.xingchiapi.com/v1") ?: "https://api.xingchiapi.com/v1"
        set(value) = prefs(this).edit().putString("base_url", value).apply()

    var Context.onboardingDone: Boolean
        get() = prefs(this).getBoolean("onboarding_done", false)
        set(value) = prefs(this).edit().putBoolean("onboarding_done", value).apply()

    fun preset(ctx: Context): Preset = PRESETS[ctx.connectMode] ?: PRESETS.getValue(MODE_MEDIUM)

    /** Returns the model string to write into opencode.json, or null to keep OpenCode's default. */
    fun effectiveModel(ctx: Context): String? {
        val chosen = ctx.selectedModel
        return when {
            chosen == DEFAULT_MODEL -> null
            chosen.isNotBlank() -> chosen
            else -> preset(ctx).model
        }
    }

    fun baseUrl(ctx: Context): String = "http://${ctx.serverHost}:${ctx.serverPort}"
}
