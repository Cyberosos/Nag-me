package com.cyberosos.nagme

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.format.DateFormat
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.io.File
import java.util.Calendar

class EditActivity : Activity() {
    private var editing: Reminder? = null
    private var audioPath = ""          // saved recording of the reminder being edited
    private var newRecording: String? = null // recorded in this screen, not saved yet
    private var pendingFile: String? = null
    private var interval = 5
    private var startMode = 0           // 0 = now, 1 = at a time
    private var startAt = 0L
    private var stopPlays = 0
    private var stopMins = 0
    private var vibrate = true
    private var saved = false

    private var recorder: MediaRecorder? = null
    private var recStart = 0L
    private var recStatus: TextView? = null
    private var player: MediaPlayer? = null

    private lateinit var root: LinearLayout
    private lateinit var labelInput: EditText
    private val handler = Handler(Looper.getMainLooper())
    private val recTick = object : Runnable {
        override fun run() {
            if (recorder == null) return
            val secs = (System.currentTimeMillis() - recStart) / 1000
            recStatus?.text = "●  Recording…  0:%02d".format(secs)
            handler.postDelayed(this, 250)
        }
    }

    private val intervals = listOf(1, 2, 5, 10, 15, 30, 60)
    private val stopOptions = listOf(
        Triple("Never", 0, 0),
        Triple("After 5 times", 5, 0),
        Triple("After 10 times", 10, 0),
        Triple("After 30 min", 0, 30),
        Triple("After 1 hour", 0, 60),
        Triple("After 2 hours", 0, 120)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra("id", -1)
        editing = if (id >= 0) Store.get(this, id) else null
        editing?.let {
            audioPath = it.audioPath
            interval = it.intervalMin
            stopPlays = it.stopAfterPlays
            stopMins = it.stopAfterMinutes
            vibrate = it.vibrate
            if (it.startAt > System.currentTimeMillis()) {
                startMode = 1
                startAt = it.startAt
            }
        }

        labelInput = EditText(this)
        labelInput.setText(editing?.label ?: "")
        labelInput.hint = "e.g. Buy eggs"
        labelInput.setTextColor(Pal.TEXT)
        labelInput.setHintTextColor(Pal.MUTED)
        labelInput.textSize = 17f
        labelInput.background = bg(Pal.CARD, 14, Pal.LINE)
        labelInput.setPadding(dp(14), dp(12), dp(14), dp(12))
        labelInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        labelInput.isSingleLine = true

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Pal.BG)
        root = vbox()
        root.setPadding(dp(20), dp(28), dp(20), dp(40))
        scroll.addView(root)
        setContentView(scroll)
        render()
    }

    override fun onPause() {
        super.onPause()
        if (recorder != null) stopRecording()
        stopPlayer()
    }

    override fun onDestroy() {
        if (!saved) newRecording?.let { File(it).delete() }
        pendingFile?.let { File(it).delete() }
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 5) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startRecording()
            else toast("Microphone permission is needed to record your voice.")
        }
    }

    private fun section(title: String) {
        root.put(label(title, 13f, Pal.ACCENT, true), top = 24)
    }

    private fun render() {
        root.removeAllViews()
        val head = hbox()
        head.put(btn("←", Pal.CARD, Pal.TEXT) { finish() }, w = -2, end = 12)
        head.put(label(if (editing == null) "New reminder" else "Edit reminder", 24f, Pal.TEXT, true), weight = 1f)
        root.put(head)

        section("1.  WHAT IS IT?")
        root.put(labelInput, top = 8)

        section("2.  RECORD YOUR VOICE")
        root.put(recordCard(), top = 8)

        section("3.  REPEAT EVERY")
        val custom = interval !in intervals
        val intItems = intervals.map { intervalText(it) to (it == interval) } +
            ((if (custom) "Custom (${intervalText(interval)})" else "Custom…") to custom)
        root.put(chipRow(intItems) { i ->
            if (i < intervals.size) {
                interval = intervals[i]
                render()
            } else {
                askNumber("Repeat every how many minutes?", interval) { v ->
                    interval = v.coerceIn(1, 24 * 60)
                    render()
                }
            }
        }, top = 8)

        section("4.  START")
        val startItems = listOf(
            "Right now" to (startMode == 0),
            (if (startMode == 1) "At ${whenText(this, startAt)}" else "At a time…") to (startMode == 1)
        )
        root.put(chipRow(startItems) { i ->
            if (i == 0) {
                startMode = 0
                render()
            } else {
                pickStartTime()
            }
        }, top = 8)
        root.put(
            label(
                if (startMode == 0) "First reminder plays in ${intervalText(interval)}, then keeps repeating."
                else "First reminder plays at that time, then every ${intervalText(interval)}.",
                13f, Pal.MUTED
            ), top = 6
        )

        section("5.  STOP AUTOMATICALLY")
        val stopItems = stopOptions.map { it.first to (it.second == stopPlays && it.third == stopMins) }
        root.put(chipRow(stopItems) { i ->
            stopPlays = stopOptions[i].second
            stopMins = stopOptions[i].third
            render()
        }, top = 8)
        root.put(label("You can always stop it earlier with the Done button.", 13f, Pal.MUTED), top = 6)

        section("6.  VIBRATION")
        val vrow = hbox()
        vrow.background = bg(Pal.CARD, 14)
        vrow.setPadding(dp(16), dp(12), dp(12), dp(12))
        vrow.put(label("Vibrate with the voice", 15f, Pal.TEXT), weight = 1f)
        val sw = Switch(this)
        sw.isChecked = vibrate
        sw.setOnCheckedChangeListener { _, v -> vibrate = v }
        vrow.put(sw, w = -2)
        root.put(vrow, top = 8)

        val save = btn(if (editing == null) "Save & start nagging" else "Save changes") { save() }
        save.textSize = 17f
        save.setPadding(dp(16), dp(18), dp(16), dp(18))
        root.put(save, top = 32)
    }

    private fun currentAudio(): String = newRecording ?: audioPath

    private fun recordCard(): View {
        val c = card()
        val cur = currentAudio()
        val hasRec = cur.isNotBlank() && File(cur).exists()
        recStatus = null
        when {
            recorder != null -> {
                val st = label("●  Recording…  0:00", 17f, Pal.RED, true)
                recStatus = st
                c.put(st)
                c.put(label("Speak clearly, e.g. \"Ahmed, don't forget the eggs!\" (max 30 seconds)", 13f, Pal.MUTED), top = 4)
                c.put(btn("⏹  Stop recording", Pal.RED, Pal.TEXT) { stopRecording() }, top = 12)
            }
            hasRec -> {
                c.put(label("✓  Recording ready", 16f, Pal.GREEN, true))
                val row = hbox()
                row.put(btn("▶ Listen", Pal.LINE, Pal.TEXT) { play(cur) }, weight = 1f, end = 8)
                row.put(btn("🔁 Re-record", Pal.LINE, Pal.TEXT) { startRecording() }, weight = 1f)
                c.put(row, top = 12)
            }
            else -> {
                c.put(label("Say your reminder out loud. Your own voice is much harder to ignore than a beep!", 13f, Pal.MUTED))
                c.put(btn("🎙️  Tap to record") { startRecording() }, top = 12)
            }
        }
        return c
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5)
            return
        }
        stopPlayer()
        val f = File(filesDir, "rec_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val rec: MediaRecorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(f.absolutePath)
            rec.setMaxDuration(30_000)
            rec.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    handler.post { stopRecording() }
                }
            }
            rec.prepare()
            rec.start()
        } catch (e: Exception) {
            try { rec.release() } catch (_: Exception) { }
            f.delete()
            toast("Couldn't start the microphone")
            return
        }
        // Throw away an earlier unsaved take.
        newRecording?.let { File(it).delete() }
        newRecording = null
        pendingFile = f.absolutePath
        recorder = rec
        recStart = System.currentTimeMillis()
        render()
        handler.post(recTick)
    }

    private fun stopRecording() {
        val rec = recorder ?: return
        recorder = null
        handler.removeCallbacks(recTick)
        val ok = try {
            rec.stop()
            true
        } catch (e: Exception) {
            false
        }
        try { rec.release() } catch (_: Exception) { }
        val p = pendingFile
        pendingFile = null
        if (ok && p != null) {
            newRecording = p
        } else {
            p?.let { File(it).delete() }
            toast("Too short, try again")
        }
        render()
    }

    private fun play(path: String) {
        stopPlayer()
        try {
            val mp = MediaPlayer()
            mp.setDataSource(path)
            mp.setOnCompletionListener { stopPlayer() }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            toast("Couldn't play the recording")
        }
    }

    private fun stopPlayer() {
        val p = player ?: return
        player = null
        try { p.stop() } catch (_: Exception) { }
        try { p.release() } catch (_: Exception) { }
    }

    private fun pickStartTime() {
        val c = Calendar.getInstance()
        if (startMode == 1 && startAt > 0) c.timeInMillis = startAt
        TimePickerDialog(this, { _, h, m ->
            val t = Calendar.getInstance()
            t.set(Calendar.HOUR_OF_DAY, h)
            t.set(Calendar.MINUTE, m)
            t.set(Calendar.SECOND, 0)
            t.set(Calendar.MILLISECOND, 0)
            if (t.timeInMillis <= System.currentTimeMillis()) t.add(Calendar.DAY_OF_MONTH, 1)
            startAt = t.timeInMillis
            startMode = 1
            render()
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), DateFormat.is24HourFormat(this)).show()
    }

    private fun askNumber(title: String, current: Int, onOk: (Int) -> Unit) {
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.setText(current.toString())
        input.setSelectAllOnFocus(true)
        val box = vbox()
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.put(input)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val v = input.text.toString().toIntOrNull()
                if (v != null && v > 0) onOk(v) else toast("Enter a number above 0")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun save() {
        if (recorder != null) stopRecording()
        val text = labelInput.text.toString().trim()
        val audio = currentAudio()
        if (text.isEmpty() && audio.isBlank()) {
            toast("Type what it's about or record your voice first")
            return
        }
        val r = editing ?: Reminder(id = Store.newId(this))
        val nr = newRecording
        if (nr != null && r.audioPath.isNotBlank() && r.audioPath != nr) File(r.audioPath).delete()
        r.label = text
        r.audioPath = audio
        r.intervalMin = interval
        r.stopAfterPlays = stopPlays
        r.stopAfterMinutes = stopMins
        r.vibrate = vibrate
        val now = System.currentTimeMillis()
        r.startAt = if (startMode == 1 && startAt > now) startAt else now
        Scheduler.cancel(this, r.id)
        Notifs.cancel(this, r.id)
        Scheduler.start(this, r)
        saved = true
        toast("Saved! First reminder ${whenText(this, r.nextAt)}")
        finish()
    }
}
