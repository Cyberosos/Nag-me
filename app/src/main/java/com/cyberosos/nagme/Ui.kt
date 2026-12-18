package com.cyberosos.nagme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Date

/** Warm brown palette. */
object Pal {
    val BG = 0xFF1E1612.toInt()
    val CARD = 0xFF2B201A.toInt()
    val LINE = 0xFF3D2E25.toInt()
    val ACCENT = 0xFFD9A066.toInt()
    val TEXT = 0xFFF3E9E0.toInt()
    val MUTED = 0xFFB8A595.toInt()
    val RED = 0xFFE0705A.toInt()
    val GREEN = 0xFF9CC58A.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.bg(color: Int, radius: Int = 16, stroke: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

fun Context.label(s: CharSequence, size: Float = 15f, color: Int = Pal.TEXT, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = s
    t.textSize = size
    t.setTextColor(color)
    if (bold) t.typeface = Typeface.DEFAULT_BOLD
    t.setLineSpacing(0f, 1.15f)
    return t
}

fun Context.btn(s: CharSequence, fill: Int = Pal.ACCENT, fg: Int = Pal.BG, onClick: () -> Unit): TextView {
    val t = label(s, 15f, fg, true)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(14), dp(12), dp(14), dp(12))
    t.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg(fill, 14), null)
    t.isClickable = true
    t.setOnClickListener { onClick() }
    return t
}

fun Context.chip(s: String, selected: Boolean, onClick: () -> Unit): TextView {
    val t = label(s, 14f, if (selected) Pal.BG else Pal.TEXT, selected)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(16), dp(9), dp(16), dp(9))
    t.background = if (selected) bg(Pal.ACCENT, 20) else bg(Pal.CARD, 20, Pal.LINE)
    t.setOnClickListener { onClick() }
    return t
}

fun Context.vbox(): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.VERTICAL
    return l
}

fun Context.hbox(): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.HORIZONTAL
    l.gravity = Gravity.CENTER_VERTICAL
    return l
}

fun Context.card(): LinearLayout {
    val c = vbox()
    c.background = bg(Pal.CARD, 18)
    c.setPadding(dp(16), dp(16), dp(16), dp(16))
    return c
}

/** Add a child. In a horizontal box, use weight or w = -2 (wrap). */
fun LinearLayout.put(v: View, top: Int = 0, weight: Float = 0f, w: Int = -1, h: Int = -2, end: Int = 0): View {
    val lp = LinearLayout.LayoutParams(if (weight > 0f) 0 else w, h, weight)
    lp.topMargin = context.dp(top)
    lp.marginEnd = context.dp(end)
    addView(v, lp)
    return v
}

fun Context.chipRow(items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit): View {
    val sv = HorizontalScrollView(this)
    sv.isHorizontalScrollBarEnabled = false
    val row = hbox()
    items.forEachIndexed { i, item ->
        row.put(chip(item.first, item.second) { onPick(i) }, w = -2, end = 8)
    }
    sv.addView(row)
    return sv
}

fun Context.toast(s: String) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

fun intervalText(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60} min"
}

fun fmtMinOfDay(ctx: Context, m: Int): String {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, m / 60)
    c.set(Calendar.MINUTE, m % 60)
    return DateFormat.getTimeFormat(ctx).format(c.time)
}

/** "today 5:00 PM", "tomorrow 8:00 AM", or a date. */
fun whenText(ctx: Context, t: Long): String {
    val time = DateFormat.getTimeFormat(ctx).format(Date(t))
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    val today = c.timeInMillis
    val day = 24 * 60 * 60 * 1000L
    return when {
        t < today + day -> "today $time"
        t < today + 2 * day -> "tomorrow $time"
        else -> DateFormat.getMediumDateFormat(ctx).format(Date(t)) + " $time"
    }
}
