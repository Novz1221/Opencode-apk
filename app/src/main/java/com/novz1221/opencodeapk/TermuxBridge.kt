package com.novz1221.opencodeapk

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64

object TermuxBridge {
    private const val D = "\$"
    private const val TERMUX_PKG = "com.termux"
    private const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
    private const val SERVICE_CLASS = "com.termux.app.RunCommandService"

    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_STDIN = "com.termux.RUN_COMMAND_STDIN"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

    private const val HOME = "/data/data/com.termux/files/home"
    private const val PREFIX = "/data/data/com.termux/files/usr"

    const val ACTION_RESULT = "com.novz1221.opencodeapk.TERMUX_RESULT"
    const val EXTRA_REQUEST_ID = "request_id"
    const val EXTRA_STDOUT = "stdout"
    const val EXTRA_STDERR = "stderr"
    const val EXTRA_EXIT_CODE = "exit_code"
    const val EXTRA_ERR_CODE = "err_code"
    const val EXTRA_ERRMSG = "errmsg"

    const val REQ_START_SERVER = "start_server"
    const val REQ_APPLY_CONFIG = "apply_config"

    const val SETUP_COMMAND =
        "echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings"

    fun isTermuxInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(TERMUX_PKG, 0) != null
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun hasRunCommandPermission(ctx: Context): Boolean =
        ctx.checkCallingOrSelfPermission(PERMISSION_RUN_COMMAND) == PackageManager.PERMISSION_GRANTED

    fun openAppPermissions(ctx: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    fun openTermux(ctx: Context) {
        val intent = ctx.packageManager.getLaunchIntentForPackage(TERMUX_PKG)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } else {
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://termux.dev/en/"))
            browser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(browser)
        }
    }

    fun sendScript(ctx: Context, script: String, requestId: String, label: String) {
        val resultIntent = Intent(ctx, ResultService::class.java).apply {
            putExtra(EXTRA_REQUEST_ID, requestId)
        }
        val flags = PendingIntent.FLAG_ONE_SHOT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val pendingResult = PendingIntent.getService(ctx, requestId.hashCode(), resultIntent, flags)

        val intent = Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PKG, SERVICE_CLASS)
            putExtra(EXTRA_COMMAND_PATH, "$PREFIX/bin/bash")
            putExtra(EXTRA_ARGUMENTS, arrayOf("-s"))
            putExtra(EXTRA_STDIN, script)
            putExtra(EXTRA_WORKDIR, HOME)
            putExtra(EXTRA_BACKGROUND, true)
            putExtra(EXTRA_COMMAND_LABEL, label)
            putExtra(EXTRA_PENDING_INTENT, pendingResult)
        }
        ctx.startService(intent)
    }

    /** Starts a detached `opencode serve` in Termux and prints the generated server password. */
    fun bootstrapScript(port: Int): String = """
set -e
CFG_DIR="${D}HOME/.opencode_apk"
mkdir -p "${D}CFG_DIR"
if [ -f "${D}CFG_DIR/serve.pid" ]; then
  OLD_PID=${D}(cat "${D}CFG_DIR/serve.pid" 2>/dev/null || true)
  if [ -n "${D}OLD_PID" ]; then kill "${D}OLD_PID" 2>/dev/null || true; fi
  sleep 1
fi
rm -f "${D}CFG_DIR/serve.log"
nohup "$PREFIX/bin/opencode" serve --hostname 127.0.0.1 --port $port > "${D}CFG_DIR/serve.log" 2>&1 < /dev/null &
NEW_PID=${D}!
echo "${D}NEW_PID" > "${D}CFG_DIR/serve.pid"
PASS=""
i=0
while [ ${D}i -lt 50 ]; do
  PASS=${D}(sed -n 's/^server password //p' "${D}CFG_DIR/serve.log" | head -1)
  [ -n "${D}PASS" ] && break
  sleep 0.4
  i=${D}(( ${D}i + 1 ))
done
if [ -z "${D}PASS" ]; then
  echo "OPENCODE_APK_ERROR: opencode serve gagal dijalankan"
  cat "${D}CFG_DIR/serve.log"
  exit 1
fi
echo "OPENCODE_APK_PASSWORD=${D}PASS"
echo "OPENCODE_APK_PID=${D}NEW_PID"
""".trimIndent()

    /** Merges model + connect mode settings into Termux's global opencode.json without losing API keys. */
    fun configScript(payloadJson: String): String {
        val b64 = Base64.encodeToString(payloadJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return """
set -e
CFG_DIR="${D}HOME/.opencode_apk"
mkdir -p "${D}CFG_DIR"
printf '%s' '$b64' | base64 -d > "${D}CFG_DIR/pending.json"
"$PREFIX/bin/bun" -e '
const fs = require("fs");
const path = require("path");
const cfgPath = "$HOME/.config/opencode/opencode.json";
const patch = JSON.parse(fs.readFileSync(process.argv[1], "utf8"));
fs.mkdirSync(path.dirname(cfgPath), { recursive: true });
let cfg = {};
try { cfg = JSON.parse(fs.readFileSync(cfgPath, "utf8") || "{}"); } catch (e) { cfg = {}; }
if (patch.model) cfg.model = patch.model;
else delete cfg.model;
cfg.providers = cfg.providers || {};
let pid = Object.keys(cfg.providers).find(
  k => cfg.providers[k] && cfg.providers[k].settings && cfg.providers[k].settings.baseURL
) || "xingchi";
cfg.providers[pid] = cfg.providers[pid] || {};
cfg.providers[pid].settings = cfg.providers[pid].settings || {};
if (patch.timeout) cfg.providers[pid].settings.timeout = patch.timeout;
if (patch.headerTimeout) cfg.providers[pid].settings.headerTimeout = patch.headerTimeout;
cfg.tool_output = cfg.tool_output || {};
if (patch.maxBytes) cfg.tool_output.max_bytes = patch.maxBytes;
fs.writeFileSync(cfgPath, JSON.stringify(cfg, null, 2) + "\n");
console.log("OPENCODE_APK_CONFIG_OK provider=" + pid + " model=" + (cfg.model || "default"));
' "${D}CFG_DIR/pending.json"
""".trimIndent()
    }
}
