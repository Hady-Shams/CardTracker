package com.example.cardtracker

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Reads the notifications of the apps the user ticked and records them straight away. */
class NotifListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val s = sbn ?: return
        try {
            val ctx = applicationContext
            val n = s.notification ?: return
            if (s.packageName == ctx.packageName) return
            val flags = n.flags
            if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            if (flags and Notification.FLAG_ONGOING_EVENT != 0) return
            if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
            if (!Prefs.notifOn(ctx).contains(s.packageName)) return
            val ex = n.extras ?: return
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = (ex.getCharSequence(Notification.EXTRA_TEXT)
                ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
            if (title.isBlank() && text.isBlank()) return
            NotifReader.capture(ctx, s.packageName, s.key ?: "", title, text, s.postTime)
        } catch (_: Exception) {
        }
    }
}

/**
 * The last few notifications that reached the app, from any ticked app, whether or not they became
 * an expense. Kept in its own file so it stays out of the backup, and never more than [KEEP] long.
 */
object NotifLog {
    private const val KEEP = 5
    private fun p(c: Context) = c.getSharedPreferences("notiflog", Context.MODE_PRIVATE)

    data class Entry(val app: String, val at: Long, val text: String)

    fun add(c: Context, app: String, text: String) {
        save(c, (listOf(Entry(app, System.currentTimeMillis(), text)) + all(c)).take(KEEP))
    }

    fun all(c: Context): List<Entry> = try {
        val a = org.json.JSONArray(p(c).getString("log", "[]") ?: "[]")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Entry(o.optString("app"), o.optLong("at"), o.optString("text"))
        }
    } catch (_: Exception) { emptyList() }

    private fun save(c: Context, l: List<Entry>) {
        val a = org.json.JSONArray()
        l.forEach { e -> a.put(org.json.JSONObject().put("app", e.app).put("at", e.at).put("text", e.text)) }
        p(c).edit().putString("log", a.toString()).apply()
    }
}

object NotifReader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** True once the user allowed notification access to this app in Android's own screen. */
    fun granted(c: Context): Boolean = runCatching {
        NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    }.getOrDefault(false)

    fun openAccess(c: Context) {
        val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { c.startActivity(i) }.onFailure {
            runCatching { c.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun rebind(c: Context) {
        if (Build.VERSION.SDK_INT >= 24) runCatching {
            NotificationListenerService.requestRebind(ComponentName(c, NotifListener::class.java))
        }
    }

    /** Keeps a local example for teaching and records the entry. */
    fun capture(c: Context, pkg: String, notifKey: String, title: String, text: String, posted: Long) {
        val body = listOf(title.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
        if (body.isBlank()) return
        if (!Prefs.notifOn(c).contains(pkg)) return
        // Recorded before any decision about it, so a notification that never becomes an expense still
        // shows in the log. A one-time code is the one thing not kept in full: it is logged as a marker.
        val label = runCatching {
            c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
        NotifLog.add(c, label, if (looksLikeCode(body)) "[one-time code, not kept]" else body)
        if (!looksLikeCode(body)) Prefs.addSample(c, pkg, body)
        val app = c.applicationContext
        val at = if (posted > 0) posted else System.currentTimeMillis()
        scope.launch {
            runCatching { SmsImporter.handleNotification(app, pkg, notifKey, body, at) }
        }
    }

    /** One-time codes are never kept, not even locally. */
    fun looksLikeCode(body: String): Boolean {
        val l = body.lowercase()
        if (listOf("otp", "one time", "one-time", "verification code", "password", "\u0631\u0645\u0632").any { l.contains(it) }) return true
        val digits = body.count { it.isDigit() }
        return digits >= 4 && digits * 3 >= body.length
    }
}
