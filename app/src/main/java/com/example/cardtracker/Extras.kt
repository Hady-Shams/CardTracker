package com.example.cardtracker

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import java.time.LocalDate
import java.time.YearMonth

private val PALETTE = listOf(
    Color(0xFF00796B), Color(0xFF3949AB), Color(0xFFF9A825), Color(0xFFD81B60),
    Color(0xFF6D4C41), Color(0xFF00ACC1), Color(0xFF7CB342), Color(0xFF8E24AA)
)

/** What was spent in a month (by purchase date), after refunds. */
fun spentIn(purchases: List<Purchase>, ym: YearMonth): Double =
    purchases.filter { runCatching { YearMonth.from(LocalDate.parse(it.purchaseDate)) == ym }.getOrDefault(false) }
        .sumOf { it.amount - it.refunded }

@Composable
fun FullScreen(title: String, onClose: () -> Unit, bottomPad: androidx.compose.ui.unit.Dp = 100.dp, content: @Composable () -> Unit) {
    // The scroll is the page root, exactly like the Expenses and Plan tabs: the padding lives inside
    // the scroll, so content runs to the bottom edge. [bottomPad] reserves room for the floating bar
    // on a tab, and drops to a small value on a page where the bar is hidden.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPad),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

// ---------- Budget ----------

@Composable
fun BudgetCard(budget: Double, purchases: List<Purchase>) {
    if (budget <= 0) return
    val spent = spentIn(purchases, YearMonth.now())
    val ratio = (spent / budget).toFloat()
    val bad = ratio >= 1f
    val warn = ratio >= 0.8f
    val container = when {
        bad -> MaterialTheme.colorScheme.errorContainer
        warn -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    M3Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Monthly budget", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
                color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text("Spent ${money(spent)} of ${money(budget)} (${pctText((ratio * 100).toInt())})")
            if (bad) Text("You passed this month's budget by ${money(spent - budget)}", fontWeight = FontWeight.SemiBold)
            else if (warn) Text("Careful: ${money(budget - spent)} left this month", fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------- Stats ----------


private fun baseShop(desc: String): String {
    val t = desc.trim()
    if (t.isEmpty()) return "No merchant"
    return t.take(24)
}

private fun shopName(desc: String, groups: Map<String, String>): String {
    val b = baseShop(desc)
    return groups[b.lowercase()] ?: b
}




// ---------- Calendar ----------

@Composable
fun CalendarDialog(cards: List<Card>, purchases: List<Purchase>, onClose: () -> Unit) {
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val dues = cards.flatMap { c -> Calculator.monthly(c, purchases, false).map { Triple(it.date, c, it.amount) } }
    val inMonth = dues.filter { YearMonth.from(it.first) == ym }
    val byDay = inMonth.groupBy { it.first.dayOfMonth }
    FullScreen("Payments calendar", onClose, 16.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { ym = ym.minusMonths(1) }) { Text("<") }
            Text("${ym.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${ym.year}", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { ym = ym.plusMonths(1) }) { Text(">") }
        }
        val offset = ym.atDay(1).dayOfWeek.value % 7 // Sunday first
        val cells = offset + ym.lengthOfMonth()
        val rows = (cells + 6) / 7
        Row(Modifier.fillMaxWidth()) {
            listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (cI in 0 until 7) {
                    val day = r * 7 + cI - offset + 1
                    val valid = day in 1..ym.lengthOfMonth()
                    val due = if (valid) byDay[day] else null
                    Box(
                        Modifier.weight(1f).height(52.dp).padding(1.dp)
                            .background(
                                if (due != null) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (valid) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$day", style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (due != null) FontWeight.Bold else FontWeight.Normal)
                            if (due != null) Text(money(due.sumOf { it.third }).substringBefore('.'), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        if (inMonth.isEmpty()) Text("Nothing due this month")
        inMonth.sortedBy { it.first }.forEach { (d, c, a) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$d  ${c.label}")
                Text(money(a), fontWeight = FontWeight.SemiBold)
            }
        }
        if (inMonth.isNotEmpty()) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Month total", fontWeight = FontWeight.SemiBold)
                Text(money(inMonth.sumOf { it.third }), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---------- Search ----------

@Composable
fun SearchDialog(cards: List<Card>, purchases: List<Purchase>, onOpen: (Card, Purchase) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var cardId by remember { mutableStateOf<Int?>(null) }
    var unpaidOnly by remember { mutableStateOf(false) }
    var minT by remember { mutableStateOf("") }
    var maxT by remember { mutableStateOf("") }
    var range by remember { mutableStateOf(0) } // 0 all, 1 this month, 2 last 3 months
    val minV = minT.toDoubleOrNull()
    val maxV = maxT.toDoubleOrNull()
    val today = LocalDate.now()
    val res = purchases.filter { p ->
        (q.isBlank() || p.description.contains(q.trim(), true)) &&
            (cardId == null || p.cardId == cardId) &&
            (!unpaidOnly || p.paidInstallments < p.months) &&
            (minV == null || p.amount >= minV) && (maxV == null || p.amount <= maxV) &&
            when (range) {
                1 -> runCatching { YearMonth.from(LocalDate.parse(p.purchaseDate)) == YearMonth.now() }.getOrDefault(false)
                2 -> runCatching { !LocalDate.parse(p.purchaseDate).isBefore(today.minusMonths(3)) }.getOrDefault(false)
                else -> true
            }
    }.sortedByDescending { it.purchaseDate }
    FullScreen("Search purchases", onClose) {
        OutlinedTextField(q, { q = it }, label = { Text("Search description") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(cardId == null, { cardId = null }, { Text("All cards") })
            cards.forEach { c -> FilterChip(cardId == c.id, { cardId = if (cardId == c.id) null else c.id }, { Text(c.label) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(range == 0, { range = 0 }, { Text("Any date") })
            FilterChip(range == 1, { range = 1 }, { Text("This month") })
            FilterChip(range == 2, { range = 2 }, { Text("Last 3 months") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(minT, { minT = it }, label = { Text("Min amount") }, modifier = Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(maxT, { maxT = it }, label = { Text("Max amount") }, modifier = Modifier.weight(1f), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(unpaidOnly, { unpaidOnly = it }); Text("Not fully paid only")
        }
        Text("${res.size} results, total ${money(res.sumOf { it.amount })}", style = MaterialTheme.typography.labelLarge)
        res.forEach { p ->
            val card = cards.firstOrNull { it.id == p.cardId }
            if (card != null) {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().clickable { onOpen(card, p) }.padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(p.description.ifBlank { "No description" })
                        Text("${p.purchaseDate} - ${card.label}" + if (p.months > 1) " - ${p.paidInstallments}/${p.months} paid" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(p.amount), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------- Settings ----------

fun deviceSecure(c: Context): Boolean =
    (c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure

@Composable
fun SettingsDialog(
    onClose: () -> Unit,
    onDepthChanged: (Boolean) -> Unit = {},
    onBudgetSaved: () -> Unit,
    onExport: () -> Unit,
    onRestorePicked: () -> Unit,
    onExportCsv: () -> Unit = {},
    onLockChanged: (Boolean) -> Unit,
    onThemeChanged: (Boolean) -> Unit = {},
    onRepairImport: () -> Unit = {},
    onPickSms: (String) -> Unit = {},
    toast: (String) -> Unit
) {
    val ctx = LocalContext.current
    var reminders by remember { mutableStateOf(Prefs.reminders(ctx)) }
    var lock by remember { mutableStateOf(Prefs.lock(ctx)) }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { Prefs.setReminders(ctx, true); reminders = true; Reminders.schedule(ctx) }
        else toast("Notifications are not allowed, reminders stay off")
    }
    var rulesPage by remember { mutableStateOf(0) }   // 0 Settings, 1 App Rules, 2 Message Learner, 3 Categories Rules, 4 Apps to read, 5 SMS senders, 6 Merchants Rules
    var learnerScope by remember { mutableStateOf<String?>(null) }
    var backTo by remember { mutableStateOf(1) }
    // Tell the host when a sub-page is open, so it can hide the bottom bar the way a full page does.
    LaunchedEffect(rulesPage) { onDepthChanged(rulesPage != 0) }
    androidx.activity.compose.BackHandler(enabled = rulesPage != 0) {
        rulesPage = when {
            rulesPage == 2 -> backTo
            rulesPage == 3 || rulesPage == 6 -> 1
            else -> 0
        }
    }
    if (rulesPage == 1) FullScreen("App Rules", { rulesPage = 0 }, 16.dp) { AppRulesPage({ learnerScope = null; backTo = 1; rulesPage = 2 }, { rulesPage = 3 }, { rulesPage = 6 }) }
    else if (rulesPage == 2) FullScreen("Message Learner", { rulesPage = backTo }, 16.dp) { MessageLearnerPage(toast, learnerScope, learnerScope != null) }
    else if (rulesPage == 3) FullScreen("Categories Rules", { rulesPage = 1 }, 16.dp) { LearnedMerchantsPage() }
    else if (rulesPage == 6) FullScreen("Merchants Rules", { rulesPage = 1 }, 16.dp) { MerchantsRulesPage() }
    else if (rulesPage == 4) FullScreen("Apps to read", { rulesPage = 0 }, 16.dp) { AppsToReadPage(toast) { src -> learnerScope = src; backTo = 4; rulesPage = 2 } }
    else if (rulesPage == 5) FullScreen("SMS senders", { rulesPage = 0 }, 16.dp) { SmsSendersPage(toast, { src -> learnerScope = src; backTo = 5; rulesPage = 2 }, onPickSms) }
    else FullScreen("Settings", onClose) {
        NotifAccessRow(toast, onOpen = { rulesPage = 4 })
        SourceNavRow("SMS senders", "Which bank senders the app may read, and the cards their messages belong to.", { rulesPage = 5 })
        AppearanceAndCategories(onThemeChanged)
        AppRulesRow { rulesPage = 1 }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Payment reminders", style = MaterialTheme.typography.titleMedium)
                Text("Notification before each card's due date, at the time below.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(reminders, { on ->
                if (!on) { Prefs.setReminders(ctx, false); reminders = false; Reminders.schedule(ctx) }
                else if (Build.VERSION.SDK_INT >= 33 &&
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                else { Prefs.setReminders(ctx, true); reminders = true; Reminders.schedule(ctx) }
            })
        }
        var daysText by remember { mutableStateOf(Prefs.reminderDays(ctx).let { if (it < 0) "" else it.toString() }) }
        var timeText by remember { mutableStateOf(Prefs.reminderTimeText(ctx)) }
        var pickTime by remember { mutableStateOf(false) }
        if (pickTime) ReminderTimeDialog(Prefs.reminderHour(ctx), Prefs.reminderMinute(ctx), { pickTime = false }) { h, m ->
            Prefs.setReminderTime(ctx, h, m); timeText = Prefs.reminderTimeText(ctx); pickTime = false; Reminders.schedule(ctx)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = daysText,
                onValueChange = {
                    val t = it.filter { ch -> ch.isDigit() }.take(3)
                    daysText = t
                    Prefs.setReminderDays(ctx, t.toIntOrNull() ?: -1)
                },
                modifier = Modifier.weight(1f), singleLine = true,
                label = { Text("Days before due date") }, placeholder = { Text("3, 1, 0") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            OutlinedButton(onClick = { pickTime = true }) { Text(timeText) }
        }
        Text("Leave the days empty to keep the old reminders (3 days, 1 day and the day itself). Type a number for one reminder that many days before the due date (0 = the day itself). The time applies to card and recurring reminders.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("App lock", style = MaterialTheme.typography.titleMedium)
                Text("Ask for fingerprint, face or the phone PIN/pattern when opening the app.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(lock, { on ->
                if (on && !deviceSecure(ctx)) toast("Set a screen lock (PIN, pattern or fingerprint) on the phone first")
                else { Prefs.setLock(ctx, on); lock = on; onLockChanged(on) }
            })
        }
        HorizontalDivider()
        Text("Backup", style = MaterialTheme.typography.titleMedium)
        Text("Saves all cards and purchases to a file you choose (Drive, Downloads...). Restore replaces everything in the app with the file.", style = MaterialTheme.typography.bodySmall)
        var withPhotos by remember { mutableStateOf(Prefs.backupPhotos(ctx)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Include photos", Modifier.weight(1f))
            Switch(withPhotos, { withPhotos = it; Prefs.setBackupPhotos(ctx, it) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onExport) { Text("Export backup") }
            OutlinedButton(onClick = onRestorePicked) { Text("Restore from file") }
        }
        Text("Spreadsheet: a CSV sheet of all purchases and expenses (date, type, merchant, category, amount, card) that opens in Excel / Google Sheets.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onExportCsv) { Text("Export sheet (CSV)") }
        HorizontalDivider()
        Text("Home screen widget: long-press the home screen > Widgets > Card Tracker.", style = MaterialTheme.typography.bodySmall)
    }
}



@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, onPick: (Int, Int) -> Unit) {
    val st = androidx.compose.material3.rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reminder time") },
        text = { androidx.compose.material3.TimePicker(state = st) },
        confirmButton = { TextButton(onClick = { onPick(st.hour, st.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
