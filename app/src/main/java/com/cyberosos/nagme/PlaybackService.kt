package com.cyberosos.nagme

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

/** Plays reminder recordings one after another, even with the screen off. */
class PlaybackService : Service() {
    private val queue = ArrayDeque<Int>()
    private var player: MediaPlayer? = null
    private var currentId = -1
    private var focus: AudioFocusRequest? = null

    // ALARM usage = plays on alarm volume, even when the phone is on silent.
    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    companion object {
        var instance: PlaybackService? = null

        fun start(ctx: Context, id: Int) {
            val i = Intent(ctx, PlaybackService::class.java).putExtra("id", id)
            try {
                ctx.startForegroundService(i)
            } catch (e: Exception) {
                // If Android refuses to play, at least show the notification.
                Store.get(ctx, id)?.let { Notifs.post(ctx, it) }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        releasePlayer()
        abandonFocus()
        instance = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getIntExtra("id", -1) ?: -1
        val r = Store.get(this, id)
        val n = Notifs.playing(this, r?.title() ?: "Reminder")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifs.PLAYING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(Notifs.PLAYING_ID, n)
        }
        if (r != null && currentId != id && !queue.contains(id)) queue.addLast(id)
        if (player == null) playNext()
        return START_NOT_STICKY
    }

    fun stopId(id: Int) {
        queue.remove(id)
        if (currentId == id) playNext()
    }

    private fun playNext() {
        releasePlayer()
        val id = queue.removeFirstOrNull()
        if (id == null) {
            finishAll()
            return
        }
        val r = Store.get(this, id)
        if (r == null) {
            playNext()
            return
        }
        currentId = id
        Notifs.post(this, r)
        if (r.vibrate) vibrate()
        requestFocus()

        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(attrs)
            if (r.hasAudio()) {
                mp.setDataSource(r.audioPath)
            } else {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                mp.setDataSource(this, uri)
            }
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setOnCompletionListener { playNext() }
            mp.setOnErrorListener { _, _, _ ->
                playNext()
                true
            }
            mp.prepare()
            player = mp
            mp.start()
        } catch (e: Exception) {
            try { mp.release() } catch (_: Exception) { }
            player = null
            currentId = -1
            playNext()
        }
    }

    private fun releasePlayer() {
        val p = player
        player = null
        currentId = -1
        if (p != null) {
            try { p.stop() } catch (_: Exception) { }
            try { p.release() } catch (_: Exception) { }
        }
    }

    private fun finishAll() {
        abandonFocus()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 400, 200, 400, 200, 700)
            v.vibrate(VibrationEffect.createWaveform(pattern, -1), attrs)
        } catch (_: Exception) { }
    }

    private fun requestFocus() {
        if (focus != null) return
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build()
            am.requestAudioFocus(req)
            focus = req
        } catch (_: Exception) { }
    }

    private fun abandonFocus() {
        val f = focus ?: return
        focus = null
        try {
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(f)
        } catch (_: Exception) { }
    }
}
