package com.novz1221.opencodeapk

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

object Ui {
    fun dp(ctx: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), ctx.resources.displayMetrics).toInt()

    fun TextView.style(sizeSp: Float, color: Int, bold: Boolean = false, gravity: Int = Gravity.START): TextView = apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        this.gravity = gravity
    }

    fun row(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    fun compact(ctx: Context, label: String): Button = Button(ctx).apply {
        text = label
        textSize = 12.5f
        setTextColor(ctx.getColor(R.color.accent_strong))
        setBackgroundColor(ctx.getColor(R.color.surface_alt))
        val pad = dp(ctx, 10)
        setPadding(pad, dp(ctx, 8), pad, dp(ctx, 8))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(ctx, 6), 0, 0, 0) }
    }

    fun miniButton(ctx: Context, label: String): Button = Button(ctx).apply {
        text = label
        textSize = 11f
        setTextColor(ctx.getColor(R.color.accent_strong))
        setBackgroundColor(ctx.getColor(R.color.surface_alt))
        val pad = dp(ctx, 7)
        setPadding(pad, dp(ctx, 3), pad, dp(ctx, 3))
        minWidth = 0
        minHeight = 0
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(ctx, 3), 0, 0, 0) }
    }
}
