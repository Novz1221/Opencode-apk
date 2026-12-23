package com.novz1221.opencodeapk

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.File

/** Optional Accessibility bridge: screen UI dump + tap/swipe gestures for OpenCode. */
class OpenCodeAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var instance: OpenCodeAccessibilityService? = null

        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.contains(ctx.packageName)
        }
    }

    override fun onServiceConnected() {
        instance = this
        super.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 90)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 320)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    /** Dumps current screen UI hierarchy to filesDir/screen/ui.xml for OpenCode to read. */
    fun dumpUi(ctx: Context): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder("<screen>\n")
        var count = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 12 || count > 400) return
            count++
            val text = node.text?.toString()?.replace("&", "&amp;")?.replace("<", "&lt;") ?: ""
            val desc = node.contentDescription?.toString()?.replace("&", "&amp;")?.replace("<", "&lt;") ?: ""
            val r = android.graphics.Rect()
            node.getBoundsInScreen(r)
            sb.append("  ".repeat(depth)).append("<node text=\"").append(text)
                .append("\" desc=\"").append(desc).append("\" bounds=\"")
                .append(r.left).append(',').append(r.top).append(',').append(r.right).append(',').append(r.bottom)
                .append("\" clickable=\"").append(node.isClickable).append("\"/>\n")
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        sb.append("</screen>\n")
        val dir = File(ctx.filesDir, "screen")
        dir.mkdirs()
        val out = File(dir, "ui.xml")
        out.writeText(sb.toString())
        return out.absolutePath
    }
}
