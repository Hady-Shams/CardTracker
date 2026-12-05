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

/** Small settings kept on the phone. */
object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun cashStart(c: Context): Double = (p(c).getString("cashStart", "0") ?: "0").toDoubleOrNull() ?: 0.0
    fun setCashStart(c: Context, v: Double) = p(c).edit().putString("cashStart", v.toString()).apply()
    fun backupPhotos(c: Context): Boolean = p(c).getBoolean("backupPhotos", true)
    fun setBackupPhotos(c: Context, v: Boolean) = p(c).edit().putBoolean("backupPhotos", v).apply()
    fun budget(c: Context): Double = 0.0   // monthly budget setting was removed in 9.8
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

    /** Every setting as JSON, for the backup file. */
    fun exportAll(c: Context): org.json.JSONObject {
        val o = org.json.JSONObject()
        p(c).all.forEach { (k, v) ->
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

    /** Schedules the next check at about 9:00 tomorrow or today (whichever is next). */
    fun schedule(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!Prefs.reminders(c) && !Prefs.recurRemind(c)) { am.cancel(pending(c)); return }
        var at = LocalDateTime.now().withHour(9).withMinute(0).withSecond(0).withNano(0)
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
            if (days != 3L && days != 1L && days != 0L) continue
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
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pr = goAsync()
        Thread {
            try { update(context, manager, ids) } catch (_: Exception) {} finally { pr.finish() }
        }.start()
    }

    companion object {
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
            val next = cards.map { Calculator.summarize(it, purchases, today) }
                .filter { it.dueDate != null }.minByOrNull { it.dueDate!! }
            // Safe to spend this month (same logic as the in-app card).
            val safeText = try {
                val expenses = runBlocking { db.expenseDao().all() }.filter { it.deletedAt == null }
                val recurring = runBlocking { db.recurringDao().all() }
                val income = runBlocking { db.incomeDao().all() }
                val sr = SafeToSpend.compute(cards, purchases, expenses, recurring, income, today)
                if (sr.income > 0) "Safe to spend: " + money(sr.safe).substringBefore('.') else ""
            } catch (_: Exception) { "" }
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val addExpense = PendingIntent.getActivity(
                c, 99, Intent(c, MainActivity::class.java).putExtra("openAddExpense", true),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            for (id in ids) {
                val v = RemoteViews(c.packageName, R.layout.widget_due)
                if (next == null) {
                    v.setTextViewText(R.id.w_title, "Expenses Tracker")
                    v.setTextViewText(R.id.w_amount, "Nothing due")
                    v.setTextViewText(R.id.w_sub, safeText)
                } else {
                    val days = ChronoUnit.DAYS.between(today, next.dueDate)
                    v.setTextViewText(R.id.w_title, "Next payment: " + next.card.label)
                    v.setTextViewText(R.id.w_amount, money(next.dueAmount))
                    v.setTextViewText(
                        R.id.w_sub,
                        "by ${next.dueDate}  (" + (if (days < 0) "overdue ${-days}d" else if (days == 0L) "today" else "$days days") + ")" +
                            if (safeText.isNotEmpty()) "\n$safeText" else ""
                    )
                }
                v.setOnClickPendingIntent(R.id.w_root, open)
                v.setOnClickPendingIntent(R.id.w_add, addExpense)
                m.updateAppWidget(id, v)
            }
        }
    }
}
