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
            MODE_LOW, "Low", "opencode/hy4-flash-free",
            60_000, 30_000, 16_384,
            "Model gratis cepat • output 16 KB"
        ),
        MODE_MEDIUM to Preset(
            MODE_MEDIUM, "Medium", "opencode/mimo-v2.6-flash-free",
            180_000, 90_000, 51_200,
            "Seimbang • output 50 KB"
        ),
        MODE_HIGH to Preset(
            MODE_HIGH, "High", "opencode/nemotron-3.5-super-vl-free",
            600_000, 300_000, 102_400,
            "Paling kuat • output 100 KB"
        )
    )

    val MODEL_OPTIONS = listOf(
        "opencode/hy4-flash-free",
        "opencode/deepseek-v4.1-flash-free",
        "opencode/flint-v1.1-free",
        "opencode/iceman-free",
        "opencode/mimo-v2.6-flash-free",
        "opencode/muse-ember-1.1-free",
        "opencode/nemotron-3.5-lightning-free",
        "opencode/nemotron-3.5-super-vl-free",
        "opencode/subq-savant-1.4-free",
        "opencode/big-pickle"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var Context.externalMode: Boolean
        get() = prefs(this).getBoolean("external_mode", false)
        set(value) = prefs(this).edit().putBoolean("external_mode", value).apply()

    var Context.externalHost: String
        get() = prefs(this).getString("ext_host", "127.0.0.1") ?: "127.0.0.1"
        set(value) = prefs(this).edit().putString("ext_host", value).apply()

    var Context.externalPort: Int
        get() = prefs(this).getInt("ext_port", 4096)
        set(value) = prefs(this).edit().putInt("ext_port", value).apply()

    var Context.externalPassword: String
        get() = prefs(this).getString("ext_password", "") ?: ""
        set(value) = prefs(this).edit().putString("ext_password", value).apply()

    var Context.serverHost: String
        get() = if (externalMode) externalHost else (prefs(this).getString("host", "127.0.0.1") ?: "127.0.0.1")
        set(value) = prefs(this).edit().putString("host", value).apply()

    var Context.serverPort: Int
        get() = if (externalMode) externalPort else prefs(this).getInt("port", 4096)
        set(value) = prefs(this).edit().putInt("port", value).apply()

    var Context.serverPassword: String
        get() = if (externalMode) externalPassword else (prefs(this).getString("password", "") ?: "")
        set(value) = prefs(this).edit().putString("password", value).apply()

    var Context.floatingMic: Boolean
        get() = prefs(this).getBoolean("floating_mic", false)
        set(value) = prefs(this).edit().putBoolean("floating_mic", value).apply()

    var Context.useShizuku: Boolean
        get() = prefs(this).getBoolean("use_shizuku", false)
        set(value) = prefs(this).edit().putBoolean("use_shizuku", value).apply()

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
