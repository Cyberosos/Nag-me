package com.cyberosos.nagme

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView

object Setup {
    fun notifOk(ctx: Context) = Notifs.enabled(ctx)
    fun exactOk(ctx: Context) = Scheduler.canExact(ctx)
    fun batteryOk(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }
    fun allGood(ctx: Context) = notifOk(ctx) && exactOk(ctx) && batteryOk(ctx)
}

class SetupActivity : Activity() {
    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Pal.BG)
        root = vbox()
        root.setPadding(dp(20), dp(28), dp(20), dp(40))
        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun render() {
        root.removeAllViews()
        val head = hbox()
        head.put(btn("←", Pal.CARD, Pal.TEXT) { finish() }, w = -2, end = 12)
        head.put(label("Phone setup", 24f, Pal.TEXT, true), weight = 1f)
        root.put(head)
        root.put(
            label("Do these once so your OnePlus never stops your reminders. Come back here after each step.", 14f, Pal.MUTED),
            top = 10
        )

        step(
            "1. Allow notifications",
            "Needed for the Done and Snooze buttons.",
            Setup.notifOk(this), "Allow"
        ) {
            if (Build.VERSION.SDK_INT >= 33 && !Notifs.canPost(this)) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            } else {
                go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }

        step(
            "2. Allow exact alarms",
            "Lets reminders fire on the exact minute.",
            Setup.exactOk(this), "Allow"
        ) {
            if (Build.VERSION.SDK_INT >= 31) {
                go(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
        }

        step(
            "3. Turn off battery optimization",
            "Choose \"Allow\" / \"Don't optimize\" so Android doesn't put the app to sleep.",
            Setup.batteryOk(this), "Open"
        ) {
            val ok = go(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")), quiet = true)
            if (!ok) go(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        step(
            "4. OnePlus: allow background activity",
            "In App info → Battery usage, turn ON \"Allow background activity\" and \"Allow auto-launch\" (names can differ slightly).",
            null, "Open App info"
        ) {
            go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }

        step(
            "5. Lock the app in Recents",
            "Open your recent apps, then long-press Nag Me (or its menu) and choose Lock. Clearing recents then won't kill it.",
            null, null
        ) { }

        step(
            "6. Turn up ALARM volume",
            "Reminders play on alarm volume, so they work even on silent. Make sure alarm volume isn't at zero.",
            null, "Sound settings"
        ) {
            go(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    }

    private fun step(title: String, desc: String, ok: Boolean?, action: String?, onClick: () -> Unit) {
        val c = card()
        val top = hbox()
        top.put(label(title, 16f, Pal.TEXT, true), weight = 1f)
        when (ok) {
            true -> top.put(label("✓ Done", 13f, Pal.GREEN, true), w = -2)
            false -> top.put(label("Needed", 13f, Pal.RED, true), w = -2)
            null -> top.put(label("Manual", 13f, Pal.MUTED, true), w = -2)
        }
        c.put(top)
        c.put(label(desc, 13f, Pal.MUTED), top = 4)
        if (action != null && ok != true) {
            c.put(btn(action, if (ok == false) Pal.ACCENT else Pal.LINE, if (ok == false) Pal.BG else Pal.TEXT) { onClick() }, top = 12)
        }
        root.put(c, top = 12)
    }

    private fun go(i: Intent, quiet: Boolean = false): Boolean {
        return try {
            startActivity(i)
            true
        } catch (e: Exception) {
            if (!quiet) toast("Couldn't open that screen. Find it in Settings → Apps → Nag Me.")
            false
        }
    }
}
