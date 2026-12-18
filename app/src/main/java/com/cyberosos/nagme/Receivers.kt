package com.cyberosos.nagme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires every interval: plays the reminder and books the next one. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        val r = Store.get(ctx, id) ?: return
        if (!r.active) return
        val now = System.currentTimeMillis()

        if (Scheduler.inQuiet(ctx, now)) {
            Scheduler.schedule(ctx, r, Scheduler.adjustForQuiet(ctx, now))
            return
        }

        r.playedCount += 1
        if (Scheduler.shouldStop(r, now)) {
            r.active = false
            r.nextAt = 0L
            Store.upsert(ctx, r)
        } else {
            Scheduler.schedule(ctx, r, Scheduler.nextFire(ctx, r, now))
        }
        PlaybackService.start(ctx, id)
    }
}

/** Done / Snooze buttons on the notification. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val DONE = "com.cyberosos.nagme.DONE"
        const val SNOOZE = "com.cyberosos.nagme.SNOOZE"
        const val SNOOZE_MIN = 10
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        PlaybackService.instance?.stopId(id)
        val r = Store.get(ctx, id)
        if (r == null) {
            Notifs.cancel(ctx, id)
            return
        }
        when (intent.action) {
            DONE -> Scheduler.stop(ctx, r)
            SNOOZE -> {
                Notifs.cancel(ctx, id)
                if (r.active) {
                    val at = System.currentTimeMillis() + SNOOZE_MIN * 60_000L
                    Scheduler.schedule(ctx, r, Scheduler.adjustForQuiet(ctx, at))
                }
            }
        }
    }
}

/** Phone restarted or app updated: book all active reminders again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Scheduler.rescheduleAll(ctx)
    }
}
