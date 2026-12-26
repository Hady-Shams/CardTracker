package com.example.cardtracker

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The mark colour every marked item starts with. */
val MARK_RED = 0xFFE53935.toInt()

/** Small settings kept on the phone. */
object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun cashStart(c: Context): Double = (p(c).getString("cashStart", "0") ?: "0").toDoubleOrNull() ?: 0.0
    fun setCashStart(c: Context, v: Double) = p(c).edit().putString("cashStart", v.toString()).apply()
    fun backupPhotos(c: Context): Boolean = p(c).getBoolean("backupPhotos", true)
    fun setBackupPhotos(c: Context, v: Boolean) = p(c).edit().putBoolean("backupPhotos", v).apply()
    /** Which way the Expenses donut cuts the month: false = categories, true = merchants. */
    fun donutMerchants(c: Context): Boolean = p(c).getBoolean("donutMerchants", false)
    fun setDonutMerchants(c: Context, v: Boolean) = p(c).edit().putBoolean("donutMerchants", v).apply()
    /** Whether the Home total-spent card carries the Safe to spend line. On unless he turns it off. */
    fun safeLineHome(c: Context): Boolean = p(c).getBoolean("safeLineHome", true)
    fun setSafeLineHome(c: Context, v: Boolean) = p(c).edit().putBoolean("safeLineHome", v).apply()
    /** The monthly budget the Plan tab writes. Stored as a float, but older installs may hold a string. */
    /** Colour of a marked item's dot, keyed "P<id>" for a purchase and "E<id>" for an expense. Red until he picks another. */
    fun markColor(c: Context, key: String): Int = p(c).getInt("mark:" + key, MARK_RED)
    fun setMarkColor(c: Context, key: String, color: Int) = p(c).edit().putInt("mark:" + key, color).apply()
    fun markColors(c: Context): Map<String, Int> = p(c).all.entries
        .filter { it.key.startsWith("mark:") }
        .mapNotNull { e -> (e.value as? Int)?.let { e.key.removePrefix("mark:") to it } }
        .toMap()
    /** Colour per transaction type, keyed CREDIT, DEBIT or CASH. 0 means the built-in colour. */
    fun typeColor(c: Context, type: String): Int = p(c).getInt("typecolor:" + type, 0)
    fun setTypeColor(c: Context, type: String, color: Int) = p(c).edit().putInt("typecolor:" + type, color).apply()
    /** The seven editable palette slots, in order. Stored as one comma-joined string. */
    fun markPalette(c: Context): List<Int> {
        val raw = p(c).getString("markPalette", null) ?: return DEFAULT_MARK_PALETTE
        val list = raw.split(",").mapNotNull { it.trim().toLongOrNull()?.toInt() }
        return if (list.size == DEFAULT_MARK_PALETTE.size) list else DEFAULT_MARK_PALETTE
    }
    fun setMarkPalette(c: Context, slots: List<Int>) =
        p(c).edit().putString("markPalette", slots.joinToString(",")).apply()
    fun typeColors(c: Context): Map<String, Int> = p(c).all.entries
        .filter { it.key.startsWith("typecolor:") }
        .mapNotNull { e -> (e.value as? Int)?.let { e.key.removePrefix("typecolor:") to it } }
        .toMap()
    fun budget(c: Context): Double = when (val v = p(c).all["budget"]) {
        is Float -> v.toDouble()
        is Int -> v.toDouble()
        is Long -> v.toDouble()
        is String -> v.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }
    fun setBudget(c: Context, v: Double) = p(c).edit().putFloat("budget", v.toFloat()).apply()
    fun headerColorMode(c: Context): Int = p(c).getInt("headerColorMode", 0)   // 0 = card color, 1 = app default, 2 = custom
    fun setHeaderColorMode(c: Context, v: Int) = p(c).edit().putInt("headerColorMode", v).apply()
    fun headerColorCustom(c: Context): Int = p(c).getInt("headerColorCustom", 0xFF5B6CFF.toInt())
    fun setHeaderColorCustom(c: Context, v: Int) = p(c).edit().putInt("headerColorCustom", v).apply()
    fun hdrMode(c: Context, key: String): Int = p(c).getInt("hdrMode_" + key, 0)
    fun setHdrMode(c: Context, key: String, v: Int) = p(c).edit().putInt("hdrMode_" + key, v).apply()
    fun hdrCustom(c: Context, key: String): Int = p(c).getInt("hdrCustom_" + key, 0xFF5B6CFF.toInt())
    fun setHdrCustom(c: Context, key: String, v: Int) = p(c).edit().putInt("hdrCustom_" + key, v).apply()
    fun reminders(c: Context): Boolean = p(c).getBoolean("reminders", false)
    fun setReminders(c: Context, v: Boolean) = p(c).edit().putBoolean("reminders", v).apply()
    /** Days before the due date for the one card reminder. -1 = not set: the old 3, 1 and 0 days. */
    fun reminderDays(c: Context): Int = p(c).getInt("reminderDays", -1)
    fun setReminderDays(c: Context, v: Int) = p(c).edit().putInt("reminderDays", v).apply()
    fun reminderHour(c: Context): Int = p(c).getInt("reminderHour", 9)
    fun reminderMinute(c: Context): Int = p(c).getInt("reminderMinute", 0)
    fun setReminderTime(c: Context, h: Int, m: Int) = p(c).edit().putInt("reminderHour", h).putInt("reminderMinute", m).apply()
    fun reminderTimeText(c: Context): String =
        java.time.LocalTime.of(reminderHour(c), reminderMinute(c)).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
    fun shopGroups(c: Context): Map<String, String> {
        val j = p(c).getString("shopGroups", null) ?: return emptyMap()
        return try {
            val o = org.json.JSONObject(j)
            o.keys().asSequence().associateWith { o.getString(it) }
        } catch (_: Exception) { emptyMap() }
    }
    fun setShopGroups(c: Context, m: Map<String, String>) =
        p(c).edit().putString("shopGroups", org.json.JSONObject(m).toString()).apply()
    fun sortNewest(c: Context): Boolean = p(c).getBoolean("sort_newest", true)
    fun setSortNewest(c: Context, v: Boolean) = p(c).edit().putBoolean("sort_newest", v).apply()
    /** Manual order for one Plan section ("budget" or "recurring"): row key -> position. The two never share keys. */
    fun planOrder(c: Context, section: String): Map<String, Float> {
        val prefix = "planOrder_" + section + "_"
        return p(c).all.filterKeys { it.startsWith(prefix) }
            .mapNotNull { (k, v) -> (v as? Float)?.let { k.removePrefix(prefix) to it } }.toMap()
    }

    fun setPlanOrder(c: Context, section: String, ranks: Map<String, Float>) {
        val prefix = "planOrder_" + section + "_"
        val e = p(c).edit()
        p(c).all.keys.filter { it.startsWith(prefix) }.forEach { e.remove(it) }
        ranks.forEach { (k, v) -> e.putFloat(prefix + k, v) }
        e.apply()
    }

    fun clearPlanOrder(c: Context, section: String) {
        val prefix = "planOrder_" + section + "_"
        val e = p(c).edit()
        p(c).all.keys.filter { it.startsWith(prefix) }.forEach { e.remove(it) }
        e.apply()
    }

    /** Manual order for one month on the Upcoming page: the row keys in the order he arranged them. */
    fun upcomingOrder(c: Context, month: String): List<String> {
        val j = p(c).getString("upcomingOrder_" + month, null) ?: return emptyList()
        return try { val a = org.json.JSONArray(j); (0 until a.length()).map { a.getString(it) } } catch (_: Exception) { emptyList() }
    }

    fun setUpcomingOrder(c: Context, month: String, keys: List<String>) =
        p(c).edit().putString("upcomingOrder_" + month, org.json.JSONArray(keys).toString()).apply()

    fun clearUpcomingOrder(c: Context, month: String) = p(c).edit().remove("upcomingOrder_" + month).apply()

    /** Credit keeps its own switch: it opens oldest first, and never follows Home, Debit or Cash. */
    fun sortNewestCredit(c: Context): Boolean = p(c).getBoolean("sort_newest_credit", false)
    fun setSortNewestCredit(c: Context, v: Boolean) = p(c).edit().putBoolean("sort_newest_credit", v).apply()
    fun dark(c: Context): Boolean = p(c).getBoolean("dark", true)
    fun setDark(c: Context, v: Boolean) = p(c).edit().putBoolean("dark", v).apply()
    fun repairV94Done(c: Context): Boolean = p(c).getBoolean("repairV94Done", false)
    fun setRepairV94Done(c: Context) = p(c).edit().putBoolean("repairV94Done", true).apply()

    val defaultCategories = listOf("Shopping", "Food", "Bills", "Transport", "Health", "Entertainment", "Other")
    fun categories(c: Context): List<String> {
        val j = p(c).getString("categories", null) ?: return defaultCategories
        return try {
            val a = org.json.JSONArray(j); (0 until a.length()).map { a.getString(it) }.ifEmpty { defaultCategories }
        } catch (_: Exception) { defaultCategories }
    }
    fun setCategories(c: Context, l: List<String>) =
        p(c).edit().putString("categories", org.json.JSONArray(l).toString()).apply()

    fun ruleKey(merchant: String) = merchant.trim().lowercase().take(24)
    fun rules(c: Context): Map<String, String> {
        val j = p(c).getString("rules", null) ?: return emptyMap()
        return try { val o = org.json.JSONObject(j); o.keys().asSequence().associateWith { o.getString(it) } } catch (_: Exception) { emptyMap() }
    }
    fun setRules(c: Context, m: Map<String, String>) =
        p(c).edit().putString("rules", org.json.JSONObject(m).toString()).apply()
    /** Merge history of the merchant rules, as JSON. Nothing recorded before 10.6.0, so older merges are not listed. */
    fun ruleMerges(c: Context): String = p(c).getString("ruleMerges", null) ?: "[]"
    fun setRuleMerges(c: Context, json: String) = p(c).edit().putString("ruleMerges", json).apply()
    fun categoryFor(c: Context, merchant: String): String = rules(c)[ruleKey(merchant)] ?: "Other"
    fun budgets(c: Context): Map<String, Double> {
        val j = p(c).getString("catBudgets", null) ?: return emptyMap()
        return try { val o = org.json.JSONObject(j); o.keys().asSequence().associateWith { o.getDouble(it) } } catch (_: Exception) { emptyMap() }
    }
    fun setBudgets(c: Context, m: Map<String, Double>) =
        p(c).edit().putString("catBudgets", org.json.JSONObject(m).toString()).apply()
    fun recurRemind(c: Context): Boolean = p(c).getBoolean("recurRemind", true)
    fun setRecurRemind(c: Context, v: Boolean) = p(c).edit().putBoolean("recurRemind", v).apply()
    fun catColors(c: Context): Map<String, Int> {
        val j = p(c).getString("catColors", null) ?: return emptyMap()
        return try { val o = org.json.JSONObject(j); o.keys().asSequence().associateWith { o.getInt(it) } } catch (_: Exception) { emptyMap() }
    }
    fun setCatColors(c: Context, m: Map<String, Int>) =
        p(c).edit().putString("catColors", org.json.JSONObject(m as Map<*, *>).toString()).apply()
    /** Chosen colour per recurring item, keyed by its id. Same shape as the category colours. */
    fun recColors(c: Context): Map<String, Int> {
        val j = p(c).getString("recColors", null) ?: return emptyMap()
        return try { val o = org.json.JSONObject(j); o.keys().asSequence().associateWith { o.getInt(it) } } catch (_: Exception) { emptyMap() }
    }
    fun setRecColors(c: Context, m: Map<String, Int>) =
        p(c).edit().putString("recColors", org.json.JSONObject(m as Map<*, *>).toString()).apply()

    /** Every setting as JSON, for the backup file. */
    fun exportAll(c: Context): org.json.JSONObject {
        val o = org.json.JSONObject()
        p(c).all.forEach { (k, v) ->
            if (k.startsWith("samples_")) return@forEach
            when (v) {
                is Boolean -> o.put(k, org.json.JSONObject().put("t", "b").put("v", v))
                is Float -> o.put(k, org.json.JSONObject().put("t", "f").put("v", v.toDouble()))
                is String -> o.put(k, org.json.JSONObject().put("t", "s").put("v", v))
                is Int -> o.put(k, org.json.JSONObject().put("t", "i").put("v", v))
                is Long -> o.put(k, org.json.JSONObject().put("t", "l").put("v", v))
            }
        }
        return o
    }
    fun importAll(c: Context, o: org.json.JSONObject) {
        val e = p(c).edit()
        o.keys().forEach { k ->
            if (k.startsWith("samples_")) return@forEach
            val x = o.optJSONObject(k) ?: return@forEach
            when (x.optString("t")) {
                "b" -> e.putBoolean(k, x.getBoolean("v"))
                "f" -> e.putFloat(k, x.getDouble("v").toFloat())
                "s" -> e.putString(k, x.getString("v"))
                "i" -> e.putInt(k, x.getInt("v"))
                "l" -> e.putLong(k, x.getLong("v"))
            }
        }
        e.apply()
    }
    // ----- notification reading and SMS sources (10.7) -----

    private fun strSet(c: Context, key: String): Set<String> = try {
        val a = org.json.JSONArray(p(c).getString(key, null) ?: "[]")
        (0 until a.length()).map { a.getString(it) }.toSet()
    } catch (_: Exception) { emptySet() }

    private fun setStrSet(c: Context, key: String, s: Set<String>) =
        p(c).edit().putString(key, org.json.JSONArray(s.toList()).toString()).apply()

    /** Packages whose notifications the app may read. */
    fun notifOn(c: Context): Set<String> = strSet(c, "notifOn")
    fun setNotifOn(c: Context, s: Set<String>) = setStrSet(c, "notifOn", s)

    /** Package -> "C:<cardId>" or "D:<cardId>": the card that app's purchases go to. */
    fun notifCards(c: Context): Map<String, String> {
        val j = p(c).getString("notifCards", null) ?: return emptyMap()
        return try { val o = org.json.JSONObject(j); o.keys().asSequence().associateWith { o.getString(it) } } catch (_: Exception) { emptyMap() }
    }
    fun setNotifCards(c: Context, m: Map<String, String>) =
        p(c).edit().putString("notifCards", org.json.JSONObject(m as Map<*, *>).toString()).apply()

    /** SMS senders switched off on the SMS senders screen. Absent means on. */
    fun smsOff(c: Context): Set<String> = strSet(c, "smsOff")
    fun setSmsOff(c: Context, s: Set<String>) = setStrSet(c, "smsOff", s)

    /** Local teaching examples per app, newest first. Never exported, never imported. */
    fun samples(c: Context, pkg: String): List<String> = try {
        val a = org.json.JSONArray(p(c).getString("samples_" + pkg, null) ?: "[]")
        (0 until a.length()).map { a.getString(it) }
    } catch (_: Exception) { emptyList() }

    fun addSample(c: Context, pkg: String, body: String) {
        val next = (listOf(body) + samples(c, pkg).filter { it != body }).take(20)
        p(c).edit().putString("samples_" + pkg, org.json.JSONArray(next).toString()).apply()
    }

    fun clearSamples(c: Context, pkg: String) { p(c).edit().remove("samples_" + pkg).apply() }

    fun clearAllSamples(c: Context) {
        val e = p(c).edit()
        p(c).all.keys.filter { it.startsWith("samples_") }.forEach { e.remove(it) }
        e.apply()
    }

    /** "read / recorded / not understood" over a 7 day window, per channel. */
    data class Counts(val read: Int, val recorded: Int, val bad: Int)

    private const val WEEK = 7L * 24 * 3600 * 1000

    fun counts(c: Context, channel: String): Counts {
        val since = p(c).getLong("cnt_" + channel + "_since", 0L)
        if (since == 0L || System.currentTimeMillis() - since > WEEK) return Counts(0, 0, 0)
        return Counts(
            p(c).getInt("cnt_" + channel + "_read", 0),
            p(c).getInt("cnt_" + channel + "_rec", 0),
            p(c).getInt("cnt_" + channel + "_bad", 0)
        )
    }

    fun bumpCounts(c: Context, channel: String, read: Int, recorded: Int, bad: Int) {
        val e = p(c).edit()
        val since = p(c).getLong("cnt_" + channel + "_since", 0L)
        if (since == 0L || System.currentTimeMillis() - since > WEEK) {
            e.putLong("cnt_" + channel + "_since", System.currentTimeMillis())
            e.putInt("cnt_" + channel + "_read", read)
            e.putInt("cnt_" + channel + "_rec", recorded)
            e.putInt("cnt_" + channel + "_bad", bad)
        } else {
            e.putInt("cnt_" + channel + "_read", p(c).getInt("cnt_" + channel + "_read", 0) + read)
            e.putInt("cnt_" + channel + "_rec", p(c).getInt("cnt_" + channel + "_rec", 0) + recorded)
            e.putInt("cnt_" + channel + "_bad", p(c).getInt("cnt_" + channel + "_bad", 0) + bad)
        }
        e.apply()
    }

    fun lock(c: Context): Boolean = p(c).getBoolean("lock", false)
    fun setLock(c: Context, v: Boolean) = p(c).edit().putBoolean("lock", v).apply()
    fun hideAmounts(c: Context): Boolean = p(c).getBoolean("hideAmounts", false)
    fun setHideAmounts(c: Context, v: Boolean) = p(c).edit().putBoolean("hideAmounts", v).apply()
    /** Recurring suggestions the user dismissed (lowercase merchant keys). */
    fun dismissedRecurring(c: Context): Set<String> {
        val j = p(c).getString("dismissedRecurring", null) ?: return emptySet()
        return try { val a = org.json.JSONArray(j); (0 until a.length()).map { a.getString(it) }.toSet() } catch (_: Exception) { emptySet() }
    }
    fun setDismissedRecurring(c: Context, s: Set<String>) =
        p(c).edit().putString("dismissedRecurring", org.json.JSONArray(s.toList()).toString()).apply()
}

object Reminders {
    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 77, Intent(c, ReminderReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Schedules the next check at the chosen reminder time (default 9:00), today or tomorrow, whichever is next. */
    fun schedule(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!Prefs.reminders(c) && !Prefs.recurRemind(c)) { am.cancel(pending(c)); return }
        var at = LocalDateTime.now().withHour(Prefs.reminderHour(c)).withMinute(Prefs.reminderMinute(c)).withSecond(0).withNano(0)
        if (!at.isAfter(LocalDateTime.now())) at = at.plusDays(1)
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pending(c))
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pr = goAsync()
        Thread {
            try {
                if (Prefs.reminders(context)) check(context)
                if (Prefs.recurRemind(context)) checkRecurring(context)
            } catch (_: Exception) {
            } finally {
                Reminders.schedule(context)
                pr.finish()
            }
        }.start()
    }

    private fun checkRecurring(c: Context) {
        val list = runBlocking { AppDatabase.get(c).recurringDao().all() }
        val tomorrow = LocalDate.now().plusDays(1)
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("recurring", "Recurring expenses", NotificationManager.IMPORTANCE_DEFAULT))
        }
        for (r in list) {
            if (nextOccurrence(r, LocalDate.now()) != tomorrow) continue
            val open = PendingIntent.getActivity(c, 2000 + r.id, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(c, "recurring")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Tomorrow: ${r.name}")
                .setContentText("${money(r.amount)} is due tomorrow")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try { NotificationManagerCompat.from(c).notify(2000 + r.id, n) } catch (_: SecurityException) {}
        }
    }

    private fun check(c: Context) {
        val db = AppDatabase.get(c)
        val cards = runBlocking { db.cardDao().all() }
        val purchases = runBlocking { db.purchaseDao().allActive() }
        val today = LocalDate.now()
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("due", "Payment reminders", NotificationManager.IMPORTANCE_DEFAULT))
        }
        for (card in cards) {
            val s = Calculator.summarize(card, purchases, today)
            val d = s.dueDate ?: continue
            val days = ChronoUnit.DAYS.between(today, d)
            val chosen = Prefs.reminderDays(c)
            if (chosen >= 0) { if (days != chosen.toLong()) continue }
            else if (days != 3L && days != 1L && days != 0L) continue
            val whenText = if (days == 0L) "today" else "in $days day" + if (days > 1) "s" else ""
            val open = PendingIntent.getActivity(
                c, card.id, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(c, "due")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("${card.label}: payment due $whenText")
                .setContentText("${money(s.dueAmount)} by $d")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try { NotificationManagerCompat.from(c).notify(1000 + card.id, n) } catch (_: SecurityException) {}
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Reminders.schedule(context)
        DueWidget.refresh(context)
    }
}

class DueWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE_EYE) {
            val pr = goAsync()
            Thread {
                try {
                    Prefs.setHideAmounts(context, !Prefs.hideAmounts(context))
                    val m = AppWidgetManager.getInstance(context)
                    update(context, m, m.getAppWidgetIds(ComponentName(context, DueWidget::class.java)))
                } catch (_: Exception) {} finally { pr.finish() }
            }.start()
        } else super.onReceive(context, intent)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        refresh(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pr = goAsync()
        Thread {
            try { update(context, manager, ids) } catch (_: Exception) {} finally { pr.finish() }
        }.start()
    }

    companion object {
        const val ACTION_TOGGLE_EYE = "com.example.cardtracker.TOGGLE_EYE"

        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            val ids = m.getAppWidgetIds(ComponentName(c, DueWidget::class.java))
            if (ids.isEmpty()) return
            Thread { try { update(c, m, ids) } catch (_: Exception) {} }.start()
        }

        private fun update(c: Context, m: AppWidgetManager, ids: IntArray) {
            val db = AppDatabase.get(c)
            val cards = runBlocking { db.cardDao().all() }
            val purchases = runBlocking { db.purchaseDao().allActive() }
            val today = LocalDate.now()
            val hidden = Prefs.hideAmounts(c)
            val dots = "\u2022\u2022\u2022"
            // Safe to spend this month (same logic as the in-app card).
            val safeText = try {
                val expenses = runBlocking { db.expenseDao().all() }.filter { it.deletedAt == null }
                val recurring = runBlocking { db.recurringDao().all() }
                val income = runBlocking { db.incomeDao().all() }
                val sr = SafeToSpend.compute(cards, purchases, expenses, recurring, income, today)
                if (hidden) dots else if (sr.income > 0) money(sr.safe).substringBefore('.') else "-"
            } catch (_: Exception) { "-" }
            // Upcoming: the This Month total (same section as the Upcoming page).
            val upText = try {
                val recurring = runBlocking { db.recurringDao().all() }
                val total = Upcoming.list(cards, purchases, recurring, today).filter { Upcoming.isThisMonth(it, today) }.sumOf { it.amount }
                if (hidden) dots else money(total)
            } catch (_: Exception) { "-" }
            val addExpense = PendingIntent.getActivity(
                c, 99, Intent(c, MainActivity::class.java).putExtra("openAddExpense", true),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val openApp = PendingIntent.getActivity(
                c, 97, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val toggle = PendingIntent.getBroadcast(
                c, 98, Intent(c, DueWidget::class.java).setAction(ACTION_TOGGLE_EYE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            for (id in ids) {
                // Tall layout when the widget is 90dp or taller, compact 4x1 layout otherwise.
                val h = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                val v = RemoteViews(c.packageName, if (h >= 90) R.layout.widget_due else R.layout.widget_due_compact)
                v.setTextViewText(R.id.w_safe, safeText)
                v.setTextViewText(R.id.w_up, upText)
                v.setImageViewResource(R.id.w_eye, if (hidden) R.drawable.ic_eye_off else R.drawable.ic_eye_open)
                v.setOnClickPendingIntent(R.id.w_add, addExpense)
                v.setOnClickPendingIntent(R.id.w_eye, toggle)
                v.setOnClickPendingIntent(R.id.w_root, openApp)
                m.updateAppWidget(id, v)
            }
        }
    }
}
