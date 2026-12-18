package com.cyberosos.nagme

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object Scheduler {
    const val ACTION_FIRE = "com.cyberosos.nagme.FIRE"

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canExact(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 31) am(ctx).canScheduleExactAlarms() else true

    private fun firePi(ctx: Context, id: Int): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id)
        return PendingIntent.getBroadcast(
            ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(ctx: Context, r: Reminder, at: Long) {
        r.nextAt = at
        Store.upsert(ctx, r)
        val pi = firePi(ctx, r.id)
        val am = am(ctx)
        try {
            if (canExact(ctx)) {
                val show = PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
                // Alarm-clock alarms are never delayed by battery saving / Doze.
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(ctx: Context, id: Int) {
        am(ctx).cancel(firePi(ctx, id))
    }

    fun inQuiet(ctx: Context, t: Long): Boolean {
        if (!Store.quietEnabled(ctx)) return false
        val s = Store.quietStart(ctx)
        val e = Store.quietEnd(ctx)
        if (s == e) return false
        val c = Calendar.getInstance().apply { timeInMillis = t }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return if (s < e) (m >= s && m < e) else (m >= s || m < e)
    }

    /** If [t] falls inside quiet hours, move it to the moment quiet hours end. */
    fun adjustForQuiet(ctx: Context, t: Long): Long {
        if (!inQuiet(ctx, t)) return t
        val e = Store.quietEnd(ctx)
        val c = Calendar.getInstance().apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, e / 60)
            set(Calendar.MINUTE, e % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= t) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    fun firstFire(ctx: Context, r: Reminder): Long {
        val now = System.currentTimeMillis()
        val base = if (r.startAt > now + 1000) r.startAt else now + r.intervalMin * 60_000L
        return adjustForQuiet(ctx, base)
    }

    fun nextFire(ctx: Context, r: Reminder, from: Long): Long =
        adjustForQuiet(ctx, from + r.intervalMin * 60_000L)

    fun shouldStop(r: Reminder, now: Long): Boolean =
        (r.stopAfterPlays > 0 && r.playedCount >= r.stopAfterPlays) ||
            (r.stopAfterMinutes > 0 && now - r.startAt >= r.stopAfterMinutes * 60_000L)

    fun start(ctx: Context, r: Reminder) {
        r.active = true
        r.playedCount = 0
        schedule(ctx, r, firstFire(ctx, r))
    }

    fun stop(ctx: Context, r: Reminder) {
        r.active = false
        r.nextAt = 0L
        Store.upsert(ctx, r)
        cancel(ctx, r.id)
        Notifs.cancel(ctx, r.id)
    }

    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        for (r in Store.all(ctx)) {
            if (!r.active) continue
            val base = if (r.nextAt > now) r.nextAt else now + 10_000L
            schedule(ctx, r, adjustForQuiet(ctx, base))
        }
    }
}
