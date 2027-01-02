package com.end2120.memdroid.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.end2120.memdroid.R

val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
fun Context.c(id: Int) = getColor(id)

fun Context.label(
    s: CharSequence, size: Float = 15f, color: Int = c(R.color.ink), face: Typeface? = null,
) = TextView(this).apply {
    text = s
    textSize = size
    setTextColor(color)
    if (face != null) typeface = face
    includeFontPadding = false
    setLineSpacing(0f, 1.25f)
    fontFeatureSettings = "tnum"
}

fun Context.column(build: LinearLayout.() -> Unit = {}) =
    LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; build() }

fun Context.row(build: LinearLayout.() -> Unit = {}) =
    LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; build() }

fun <T : View> LinearLayout.put(
    v: T, w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f,
    top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0,
): T {
    addView(v, LinearLayout.LayoutParams(w, h, weight).apply {
        topMargin = context.dp(top); bottomMargin = context.dp(bottom)
        marginStart = context.dp(start); marginEnd = context.dp(end)
    })
    return v
}

fun Context.shape(color: Int, radius: Number, stroke: Int? = null) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (stroke != null) setStroke(dp(1), stroke)
}

fun Context.ripple(content: GradientDrawable?, radius: Number = 0): RippleDrawable {
    val tint = c(R.color.ink) and 0xFFFFFF or 0x22000000
    return RippleDrawable(ColorStateList.valueOf(tint), content, content ?: shape(-1, radius))
}

fun View.pad(h: Int = 0, v: Int = 0) = setPadding(context.dp(h), context.dp(v), context.dp(h), context.dp(v))

fun Context.divider() = View(this).apply {
    setBackgroundColor(c(R.color.line))
    layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, dp(1))
}

fun Context.toggle(checked: Boolean) = Switch(this).apply {
    fun pill(color: Int, w: Int, edge: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(13).toFloat()
        setSize(dp(w), dp(26))
        setStroke(dp(3), edge)
    }
    trackDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_checked), pill(c(R.color.m_running), 46, c(R.color.m_running)))
        addState(intArrayOf(), pill(c(R.color.m_system), 46, c(R.color.m_system)))
    }
    thumbDrawable = pill(-1, 26, 0) // 透明な縁で、つまみを内側に収める
    trackTintList = null
    thumbTintList = null
    switchMinWidth = dp(46)
    background = null
    showText = false
    isChecked = checked
}

/** 見出しと説明、右側に部品を置く1行。 */
fun Context.item(title: String, desc: String?, trailing: View? = null, onClick: (() -> Unit)? = null): LinearLayout = row {
    pad(20, 14)
    minimumHeight = dp(56)
    put(column {
        put(label(title, 16f))
        if (desc != null) put(label(desc, 13f, c(R.color.sub)), top = 4)
    }, w = 0, weight = 1f)
    if (trailing != null) put(trailing, w = WRAP_CONTENT, start = 16)
    if (onClick != null) {
        background = ripple(null)
        setOnClickListener { onClick() }
    }
}

fun Context.pageTitle(s: String) = label(s, 24f, face = MEDIUM).apply { pad(20, 20); isAccessibilityHeading = true }
