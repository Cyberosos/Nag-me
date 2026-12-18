package com.cyberosos.nagme

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var preview: MediaPlayer? = null
    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 20_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifs.ensureChannels(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Pal.BG)
        scroll.isFillViewport = true
        root = vbox()
        root.setPadding(dp(20), dp(28), dp(20), dp(40))
        scroll.addView(root)
        setContentView(scroll)
        if (Build.VERSION.SDK_INT >= 33 && !Notifs.canPost(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
        stopPreview()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun render() {
        root.removeAllViews()
        root.put(label("Nag Me", 32f, Pal.TEXT, true))
        root.put(label("Reminders in your own voice, until you get it done.", 14f, Pal.MUTED), top = 2)

        val setupOk = Setup.allGood(this)
        if (!setupOk) {
            val c = card()
            c.background = bg(Pal.CARD, 18, Pal.ACCENT)
            c.put(label("⚠️  Finish phone setup", 16f, Pal.ACCENT, true))
            c.put(
                label("OnePlus phones can silently kill reminders in the background. One minute of setup fixes it.", 14f, Pal.MUTED),
                top = 4
            )
            c.put(btn("Fix it now") { openSetup() }, top = 12)
            root.put(c, top = 20)
        }

        val newBtn = btn("🎙️   New reminder") { startActivity(Intent(this, EditActivity::class.java)) }
        newBtn.textSize = 18f
        newBtn.setPadding(dp(16), dp(20), dp(16), dp(20))
        root.put(newBtn, top = 20)

        val list = Store.all(this)
        if (list.isEmpty()) {
            val empty = label(
                "No reminders yet.\n\nTap the button above, record yourself saying something like \"Ahmed, buy eggs!\" and choose how often it should repeat.",
                14f, Pal.MUTED
            )
            empty.gravity = Gravity.CENTER
            empty.setPadding(dp(8), dp(36), dp(8), dp(36))
            root.put(empty)
        } else {
            root.put(label("YOUR REMINDERS", 12f, Pal.MUTED, true), top = 28)
            list.forEach { root.put(reminderCard(it), top = 10) }
        }

        root.put(quietCard(), top = 28)
        root.put(btn(if (setupOk) "✓  Phone setup done" else "⚙️  Phone setup", Pal.CARD, Pal.TEXT) { openSetup() }, top = 10)
    }

    private fun openSetup() {
        startActivity(Intent(this, SetupActivity::class.java))
    }

    private fun statusLine(r: Reminder): String {
        val parts = mutableListOf("Every ${intervalText(r.intervalMin)}")
        if (r.active && r.nextAt > 0) parts.add("next ${whenText(this, r.nextAt)}")
        if (r.stopAfterPlays > 0) parts.add("stops after ${r.stopAfterPlays} plays (${r.playedCount} done)")
        if (r.stopAfterMinutes > 0) parts.add("stops after ${intervalText(r.stopAfterMinutes)}")
        if (!r.hasAudio()) parts.add("no recording, uses a beep")
        return parts.joinToString(" · ")
    }

    private fun reminderCard(r: Reminder): View {
        val c = card()
        val top = hbox()
        top.put(label(r.title(), 18f, Pal.TEXT, true), weight = 1f)
        top.put(label(if (r.active) "● ON" else "PAUSED", 12f, if (r.active) Pal.GREEN else Pal.MUTED, true), w = -2)
        c.put(top)
        c.put(label(statusLine(r), 13f, Pal.MUTED), top = 6)

        val row = hbox()
        row.put(btn("▶ Listen", Pal.LINE, Pal.TEXT) { playPreview(r) }, weight = 1f, end = 8)
        row.put(btn(if (r.active) "⏸ Pause" else "⏯ Resume", Pal.LINE, Pal.TEXT) { toggle(r) }, weight = 1f, end = 8)
        row.put(btn("🗑", Pal.LINE, Pal.RED) { confirmDelete(r) }, w = -2)
        c.put(row, top = 12)

        c.isClickable = true
        c.setOnClickListener {
            startActivity(Intent(this, EditActivity::class.java).putExtra("id", r.id))
        }
        return c
    }

    private fun toggle(r: Reminder) {
        if (r.active) {
            Scheduler.stop(this, r)
            toast("Paused")
        } else {
            r.startAt = System.currentTimeMillis()
            Scheduler.start(this, r)
            toast("Back on. Next one ${whenText(this, r.nextAt)}")
        }
        render()
    }

    private fun playPreview(r: Reminder) {
        stopPreview()
        if (!r.hasAudio()) {
            toast("No recording for this one, so it plays a beep.")
            return
        }
        try {
            val mp = MediaPlayer()
            mp.setDataSource(r.audioPath)
            mp.setOnCompletionListener { stopPreview() }
            mp.prepare()
            mp.start()
            preview = mp
        } catch (e: Exception) {
            toast("Couldn't play the recording")
        }
    }

    private fun stopPreview() {
        val p = preview ?: return
        preview = null
        try { p.stop() } catch (_: Exception) { }
        try { p.release() } catch (_: Exception) { }
    }

    private fun confirmDelete(r: Reminder) {
        AlertDialog.Builder(this)
            .setTitle("Delete \"${r.title()}\"?")
            .setMessage("This removes the reminder and its recording.")
            .setPositiveButton("Delete") { _, _ ->
                Scheduler.stop(this, r)
                Store.delete(this, r.id)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun quietCard(): View {
        val c = card()
        val on = Store.quietEnabled(this)
        val head = hbox()
        head.put(label("🌙  Quiet hours", 16f, Pal.TEXT, true), weight = 1f)
        val sw = Switch(this)
        sw.isChecked = on
        sw.setOnCheckedChangeListener { _, v ->
            Store.setQuiet(this, v, Store.quietStart(this), Store.quietEnd(this))
            Scheduler.rescheduleAll(this)
            handler.post { render() }
        }
        head.put(sw, w = -2)
        c.put(head)
        c.put(label("No nagging during these hours. Reminders wait until quiet hours end.", 13f, Pal.MUTED), top = 4)
        if (on) {
            val row = hbox()
            row.put(btn("From ${fmtMinOfDay(this, Store.quietStart(this))}", Pal.LINE, Pal.TEXT) { pickQuiet(true) }, weight = 1f, end = 8)
            row.put(btn("To ${fmtMinOfDay(this, Store.quietEnd(this))}", Pal.LINE, Pal.TEXT) { pickQuiet(false) }, weight = 1f)
            c.put(row, top = 12)
        }
        return c
    }

    private fun pickQuiet(isStart: Boolean) {
        val cur = if (isStart) Store.quietStart(this) else Store.quietEnd(this)
        TimePickerDialog(this, { _, h, m ->
            val v = h * 60 + m
            val s = if (isStart) v else Store.quietStart(this)
            val e = if (isStart) Store.quietEnd(this) else v
            Store.setQuiet(this, true, s, e)
            Scheduler.rescheduleAll(this)
            render()
        }, cur / 60, cur % 60, DateFormat.is24HourFormat(this)).show()
    }
}
