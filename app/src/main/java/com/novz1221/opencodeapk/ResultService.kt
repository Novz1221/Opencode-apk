package com.novz1221.opencodeapk

import android.app.IntentService
import android.content.Intent
import android.util.Log

/** Receives stdout/stderr from Termux RUN_COMMAND background scripts. */
class ResultService : IntentService("OpenCodeResult") {

    override fun onHandleIntent(intent: Intent?) {
        if (intent == null) return
        val bundle = intent.getBundleExtra("result") ?: run {
            Log.w(TAG, "Result bundle missing")
            return
        }
        val stdout = bundle.getString("stdout").orEmpty()
        val stderr = bundle.getString("stderr").orEmpty()
        val exitCode = bundle.getInt("exitCode", -1)
        val err = bundle.getInt("err", -1)
        val errmsg = bundle.getString("errmsg").orEmpty()
        val requestId = intent.getStringExtra(TermuxBridge.EXTRA_REQUEST_ID).orEmpty()

        Log.d(TAG, "request=$requestId exit=$exitCode err=$err stdout=${stdout.take(300)} stderr=${stderr.take(300)} errmsg=$errmsg")

        val broadcast = Intent(TermuxBridge.ACTION_RESULT).apply {
            setPackage(packageName)
            putExtra(TermuxBridge.EXTRA_REQUEST_ID, requestId)
            putExtra(TermuxBridge.EXTRA_STDOUT, stdout)
            putExtra(TermuxBridge.EXTRA_STDERR, stderr)
            putExtra(TermuxBridge.EXTRA_EXIT_CODE, exitCode)
            putExtra(TermuxBridge.EXTRA_ERR_CODE, err)
            putExtra(TermuxBridge.EXTRA_ERRMSG, errmsg)
        }
        sendBroadcast(broadcast)
    }

    companion object {
        private const val TAG = "OpenCodeApk.Result"
    }
}
