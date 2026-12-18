package com.cyberosos.nagme

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Reminder(
    val id: Int,
    var label: String = "",
    var audioPath: String = "",
    var intervalMin: Int = 5,
    var startAt: Long = System.currentTimeMillis(),
    var stopAfterPlays: Int = 0,
    var stopAfterMinutes: Int = 0,
    var vibrate: Boolean = true,
    var active: Boolean = true,
    var playedCount: Int = 0,
    var nextAt: Long = 0L
) {
    fun title(): String = label.ifBlank { "Reminder" }

    fun hasAudio(): Boolean = audioPath.isNotBlank() && File(audioPath).exists()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("audioPath", audioPath)
        put("intervalMin", intervalMin)
        put("startAt", startAt)
        put("stopAfterPlays", stopAfterPlays)
        put("stopAfterMinutes", stopAfterMinutes)
        put("vibrate", vibrate)
        put("active", active)
        put("playedCount", playedCount)
        put("nextAt", nextAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Reminder = Reminder(
            id = o.getInt("id"),
            label = o.optString("label", ""),
            audioPath = o.optString("audioPath", ""),
            intervalMin = o.optInt("intervalMin", 5),
            startAt = o.optLong("startAt", 0L),
            stopAfterPlays = o.optInt("stopAfterPlays", 0),
            stopAfterMinutes = o.optInt("stopAfterMinutes", 0),
            vibrate = o.optBoolean("vibrate", true),
            active = o.optBoolean("active", true),
            playedCount = o.optInt("playedCount", 0),
            nextAt = o.optLong("nextAt", 0L)
        )
    }
}

object Store {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("nagme", Context.MODE_PRIVATE)

    fun all(ctx: Context): MutableList<Reminder> {
        val raw = prefs(ctx).getString("reminders", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { JSONArray() }
        val list = mutableListOf<Reminder>()
        for (i in 0 until arr.length()) {
            try { list.add(Reminder.fromJson(arr.getJSONObject(i))) } catch (_: Exception) { }
        }
        return list
    }

    private fun saveAll(ctx: Context, list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs(ctx).edit().putString("reminders", arr.toString()).commit()
    }

    fun get(ctx: Context, id: Int): Reminder? = all(ctx).firstOrNull { it.id == id }

    fun upsert(ctx: Context, r: Reminder) {
        val list = all(ctx)
        val i = list.indexOfFirst { it.id == r.id }
        if (i >= 0) list[i] = r else list.add(0, r)
        saveAll(ctx, list)
    }

    fun delete(ctx: Context, id: Int) {
        val list = all(ctx)
        list.firstOrNull { it.id == id }?.let { if (it.audioPath.isNotBlank()) File(it.audioPath).delete() }
        val kept = list.filter { it.id != id }
        saveAll(ctx, kept)
    }

    fun newId(ctx: Context): Int {
        val p = prefs(ctx)
        val n = p.getInt("nextId", 1)
        p.edit().putInt("nextId", n + 1).commit()
        return n
    }

    // Quiet hours (minutes of the day)
    fun quietEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("quietOn", true)
    fun quietStart(ctx: Context): Int = prefs(ctx).getInt("quietStart", 23 * 60)
    fun quietEnd(ctx: Context): Int = prefs(ctx).getInt("quietEnd", 8 * 60)

    fun setQuiet(ctx: Context, on: Boolean, start: Int, end: Int) {
        prefs(ctx).edit()
            .putBoolean("quietOn", on)
            .putInt("quietStart", start)
            .putInt("quietEnd", end)
            .commit()
    }
}
