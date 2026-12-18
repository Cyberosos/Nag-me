package com.cyberosos.nagme

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build

object Notifs {
    const val CH_REMIND = "nag_reminders"
    const val CH_PLAY = "nag_playing"
    const val PLAYING_ID = 7

    private fun nm(ctx: Context) =
        ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels(ctx: Context) {
        val nm = nm(ctx)
        if (nm.getNotificationChannel(CH_REMIND) == null) {
            val ch = NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Your voice reminders with Done and Snooze buttons"
            ch.setSound(null, null)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CH_PLAY) == null) {
            val ch = NotificationChannel(CH_PLAY, "Playing now", NotificationManager.IMPORTANCE_LOW)
            ch.setSound(null, null)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun enabled(ctx: Context): Boolean = canPost(ctx) && nm(ctx).areNotificationsEnabled()

    private fun idFor(id: Int) = 1000 + id

    private fun openPi(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionPi(ctx: Context, action: String, id: Int): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).setAction(action).putExtra("id", id)
        val code = id * 10 + (if (action == ActionReceiver.DONE) 1 else 2)
        return PendingIntent.getBroadcast(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun post(ctx: Context, r: Reminder) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val text = if (r.active) {
            "Again in ${intervalText(r.intervalMin)} · tap Done when it's handled"
        } else {
            "That was the last one (auto-stop)"
        }
        val icon = Icon.createWithResource(ctx, R.drawable.ic_stat)
        val b = Notification.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(r.title())
            .setContentText(text)
            .setColor(Pal.ACCENT)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openPi(ctx))
            .setShowWhen(true)
            .addAction(
                Notification.Action.Builder(icon, "Done ✅", actionPi(ctx, ActionReceiver.DONE, r.id)).build()
            )
        if (r.active) {
            b.addAction(
                Notification.Action.Builder(
                    icon, "Snooze ${ActionReceiver.SNOOZE_MIN} min",
                    actionPi(ctx, ActionReceiver.SNOOZE, r.id)
                ).build()
            )
        }
        try { nm(ctx).notify(idFor(r.id), b.build()) } catch (_: SecurityException) { }
    }

    fun cancel(ctx: Context, id: Int) {
        nm(ctx).cancel(idFor(id))
    }

    fun playing(ctx: Context, title: String): Notification {
        ensureChannels(ctx)
        return Notification.Builder(ctx, CH_PLAY)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Playing: $title")
            .setColor(Pal.ACCENT)
            .setContentIntent(openPi(ctx))
            .build()
    }
}
