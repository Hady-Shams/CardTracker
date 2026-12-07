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
fun FullScreen(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    // The scroll is the page root, exactly like the Expenses and Plan tabs: the padding lives inside
    // the scroll, so content runs to the bottom edge and passes under the floating bar.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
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
            Text("Spent ${money(spent)} of ${money(budget)} (${(ratio * 100).toInt()}%)")
            if (bad) Text("You passed this month's budget by ${money(spent - budget)}", fontWeight = FontWeight.SemiBold)
            else if (warn) Text("Careful: ${money(budget - spent)} left this month", fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------- Stats ----------

@Composable
fun StatsDialog(cards: List<Card>, purchases: List<Purchase>, expenses: List<Expense> = emptyList(), onClose: () -> Unit) {
    val ctx = LocalContext.current
    var shopGroups by remember { mutableStateOf(Prefs.shopGroups(ctx)) }
    FullScreen("Insights", onClose) {
        val months = (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
        InsightsSection(purchases, expenses)
        HorizontalDivider()
        var byType by remember { mutableStateOf(true) }
        Text("Spending per month (last 6 months)", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.FilterChip(byType, { byType = true }, { Text("Credit / Debit / Cash") })
            androidx.compose.material3.FilterChip(!byType, { byType = false }, { Text("By card") })
        }
        val perMonth = months.map { ym ->
            if (byType) listOf(
                spentIn(purchases, ym).coerceAtLeast(0.0),
                expenses.filter { ymOf(it.date) == ym && it.type == "DEBIT" }.sumOf { it.amount },
                expenses.filter { ymOf(it.date) == ym && it.type != "DEBIT" }.sumOf { it.amount }
            ) else cards.map { c -> spentIn(purchases.filter { it.cardId == c.id }, ym).coerceAtLeast(0.0) }
        }
        val typeColors = listOf(C_CREDIT, C_DEBIT, C_CASH)
        val maxV = (perMonth.maxOfOrNull { it.sum() } ?: 0.0).coerceAtLeast(1.0)
        Canvas(Modifier.fillMaxWidth().height(180.dp)) {
            val slot = size.width / months.size
            val barW = slot * 0.6f
            perMonth.forEachIndexed { i, vals ->
                var y = size.height
                vals.forEachIndexed { ci, v ->
                    val h = (v / maxV * size.height * 0.95).toFloat()
                    drawRect(if (byType) typeColors[ci] else PALETTE[ci % PALETTE.size], Offset(i * slot + (slot - barW) / 2, y - h), Size(barW, h))
                    y -= h
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            months.forEachIndexed { i, ym ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall)
                    Text(money(perMonth[i].sum()).substringBefore('.'), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (byType) listOf("Credit", "Debit", "Cash").forEachIndexed { i, n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(typeColors[i]))
                Text("  $n", style = MaterialTheme.typography.bodyMedium)
            }
        } else cards.forEachIndexed { i, c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(PALETTE[i % PALETTE.size]))
                Text("  " + c.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider()
        Text("Where the money went (last 6 months)", style = MaterialTheme.typography.titleMedium)
        val since = months.first().atDay(1)
        val byShop = purchases.filter { runCatching { !LocalDate.parse(it.purchaseDate).isBefore(since) }.getOrDefault(false) }
            .groupBy { shopName(it.description, shopGroups) }
            .map { (k, v) -> k to v.sumOf { it.amount - it.refunded } }
            .filter { it.second > 0 }.sortedByDescending { it.second }
        if (byShop.isEmpty()) Text("No data yet")
        else {
            val top = byShop.take(6)
            val other = byShop.drop(6).sumOf { it.second }
            val slices = top + (if (other > 0) listOf("Other" to other) else emptyList())
            val total = slices.sumOf { it.second }
            Canvas(Modifier.fillMaxWidth().height(200.dp)) {
                val d = minOf(size.width, size.height)
                var start = -90f
                slices.forEachIndexed { i, s ->
                    val sweep = (s.second / total * 360).toFloat()
                    drawArc(PALETTE[i % PALETTE.size], start, sweep, true,
                        Offset((size.width - d) / 2, 0f), Size(d, d))
                    start += sweep
                }
            }
            slices.forEachIndexed { i, s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(PALETTE[i % PALETTE.size]))
                    Text("  " + s.first, Modifier.weight(1f))
                    Text(money(s.second) + "  (" + (s.second / total * 100).toInt() + "%)")
                }
            }
        }
        HorizontalDivider()
        MergeMerchants(purchases, shopGroups) { shopGroups = it; Prefs.setShopGroups(ctx, it) }
    }
}

private fun baseShop(desc: String): String {
    val t = desc.trim()
    if (t.isEmpty()) return "No merchant"
    return t.take(24)
}

private fun shopName(desc: String, groups: Map<String, String>): String {
    val b = baseShop(desc)
    return groups[b.lowercase()] ?: b
}

@Composable
private fun MergeMerchants(purchases: List<Purchase>, groups: Map<String, String>, onChange: (Map<String, String>) -> Unit) {
    var filter by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    Text("Group merchants in the pie", style = MaterialTheme.typography.titleMedium)
    Text("Tick the names that are the same shop (for example every Amazon variant), type one name, tap Merge. Saved on the phone.", style = MaterialTheme.typography.bodySmall)
    val names = purchases.groupBy { baseShop(it.description) }
        .map { (k, v) -> k to v.sumOf { it.amount - it.refunded } }
        .sortedByDescending { it.second }
    val shown = names.filter { filter.isBlank() || it.first.contains(filter.trim(), true) }
    OutlinedTextField(filter, { filter = it }, label = { Text("Filter names (e.g. amazon)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { shown.forEach { if (it.first.lowercase() !in picked) picked.add(it.first.lowercase()) } }) { Text("Tick all shown") }
        TextButton(onClick = { picked.clear() }) { Text("Clear") }
    }
    shown.take(40).forEach { (n, t) ->
        val key = n.lowercase()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(key in picked, { if (it) picked.add(key) else picked.remove(key) })
            Column(Modifier.weight(1f)) {
                Text(n)
                groups[key]?.let { Text("now in: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
            }
            Text(money(t))
        }
    }
    OutlinedTextField(groupName, { groupName = it }, label = { Text("Group name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    Button(
        enabled = picked.isNotEmpty() && groupName.isNotBlank(),
        onClick = {
            val m = groups.toMutableMap()
            picked.forEach { m[it] = groupName.trim() }
            onChange(m); picked.clear(); groupName = ""
        }
    ) { Text("Merge ticked (${picked.size})") }
    if (groups.isNotEmpty()) {
        OutlinedButton(onClick = {
            val m = groups.toMutableMap(); picked.forEach { m.remove(it) }; onChange(m); picked.clear()
        }, enabled = picked.isNotEmpty()) { Text("Ungroup ticked") }
    }
}



// ---------- Calendar ----------

@Composable
fun CalendarDialog(cards: List<Card>, purchases: List<Purchase>, onClose: () -> Unit) {
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val dues = cards.flatMap { c -> Calculator.monthly(c, purchases, false).map { Triple(it.date, c, it.amount) } }
    val inMonth = dues.filter { YearMonth.from(it.first) == ym }
    val byDay = inMonth.groupBy { it.first.dayOfMonth }
    FullScreen("Payments calendar", onClose) {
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
    onBudgetSaved: () -> Unit,
    onExport: () -> Unit,
    onRestorePicked: () -> Unit,
    onExportCsv: () -> Unit = {},
    onExportInvestCsv: () -> Unit = {},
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
    var rulesPage by remember { mutableStateOf(0) }   // 0 Settings, 1 App Rules, 2 Message Learner, 3 Merchants, 4 Apps to read, 5 SMS senders
    var learnerScope by remember { mutableStateOf<String?>(null) }
    var backTo by remember { mutableStateOf(1) }
    androidx.activity.compose.BackHandler(enabled = rulesPage != 0) {
        rulesPage = when {
            rulesPage == 2 -> backTo
            rulesPage == 3 -> 1
            else -> 0
        }
    }
    if (rulesPage == 1) FullScreen("App Rules", { rulesPage = 0 }) { AppRulesPage({ learnerScope = null; backTo = 1; rulesPage = 2 }, { backTo = 1; rulesPage = 3 }) }
    else if (rulesPage == 2) FullScreen("Message Learner", { rulesPage = backTo }) { MessageLearnerPage(toast, learnerScope, learnerScope != null) }
    else if (rulesPage == 3) FullScreen("Merchants Categories", { rulesPage = 1 }) { LearnedMerchantsPage() }
    else if (rulesPage == 4) FullScreen("Apps to read", { rulesPage = 0 }) { AppsToReadPage(toast) { src -> learnerScope = src; backTo = 4; rulesPage = 2 } }
    else if (rulesPage == 5) FullScreen("SMS senders", { rulesPage = 0 }) { SmsSendersPage(toast, { src -> learnerScope = src; backTo = 5; rulesPage = 2 }, onPickSms) }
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
        Text("Investments: a separate CSV with accounts, typed values, deposits and withdrawals.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onExportInvestCsv) { Text("Export investments (CSV)") }
        HorizontalDivider()
        Text("Home screen widget: long-press the home screen > Widgets > Card Tracker.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun InsightsSection(purchases: List<Purchase>, expenses: List<Expense>) {
    val today = LocalDate.now()
    var picked by remember { mutableStateOf(listOf(YearMonth.from(today), YearMonth.from(today).minusMonths(1))) }
    var adding by remember { mutableStateOf(false) }
    val sorted = picked.sortedDescending()
    val ym = sorted.first()
    val last = sorted.getOrNull(1) ?: ym.minusMonths(1)
    fun total(m: YearMonth) = purchases.filter { ymOf(it.purchaseDate) == m }.sumOf { it.amount - it.refunded } +
        expenses.filter { ymOf(it.date) == m }.sumOf { it.amount }
    val now = total(ym)
    val before = total(last)
    val pct = if (before > 0) Math.round((now - before) / before * 100).toInt() else null
    val byMerchant = (purchases.filter { ymOf(it.purchaseDate) == ym }.map { it.description.ifBlank { "No merchant" } to (it.amount - it.refunded) } +
        expenses.filter { ymOf(it.date) == ym }.map { it.merchant.ifBlank { "No merchant" } to it.amount })
        .groupBy { it.first.trim().lowercase() }
        .map { (_, v) -> v.first().first to v.sumOf { it.second } }.maxByOrNull { it.second }
    val perDay = HashMap<Int, Double>()
    purchases.filter { ymOf(it.purchaseDate) == ym }.forEach { p -> runCatching { LocalDate.parse(p.purchaseDate).dayOfMonth }.getOrNull()?.let { perDay[it] = (perDay[it] ?: 0.0) + p.amount - p.refunded } }
    expenses.filter { ymOf(it.date) == ym }.forEach { e -> runCatching { LocalDate.parse(e.date).dayOfMonth }.getOrNull()?.let { perDay[it] = (perDay[it] ?: 0.0) + e.amount } }
    val busiest = perDay.maxByOrNull { it.value }
    val daysCount = if (ym == YearMonth.from(today)) today.dayOfMonth else ym.lengthOfMonth()
    val avg = now / daysCount.coerceAtLeast(1)
    fun mn(m: YearMonth) = "${m.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${m.year}"
    val ink = Color(0xFF1B1B1B)
    Text("Insights by month", style = MaterialTheme.typography.titleMedium)
    Text("Pick the months to compare. Tap a month to remove it.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        sorted.forEach { m ->
            androidx.compose.material3.FilterChip(true, { if (picked.size > 1) picked = picked - m }, { Text(mn(m) + if (picked.size > 1) "  \u2715" else "") })
        }
        androidx.compose.material3.OutlinedButton(onClick = { adding = true }) { Text("+ Add month") }
    }
    if (adding) MonthPickerDialog(ym, onPick = { if (it !in picked) picked = picked + it; adding = false }, onDismiss = { adding = false })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).background(Color(0xFFF26B3A), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp)) {
            Text("${mn(ym)} vs ${mn(last)}", color = Color.White, style = MaterialTheme.typography.labelMedium)
            Text(if (pct == null) "-" else (if (pct >= 0) "+" else "") + "$pct%", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("${money(now).substringBefore('.')} vs ${money(before).substringBefore('.')}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall)
        }
        Column(Modifier.weight(1f).background(Color(0xFF5B6CFF), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp)) {
            Text("Top merchant", color = Color.White, style = MaterialTheme.typography.labelMedium)
            Text(byMerchant?.first ?: "-", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(if (byMerchant != null && now > 0) "${money(byMerchant.second).substringBefore('.')} EGP, ${Math.round(byMerchant.second / now * 100)}% of spending" else "", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall)
        }
    }
    Row(Modifier.fillMaxWidth().background(Color(0xFFF7B731), androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("Average per day", color = ink, style = MaterialTheme.typography.labelMedium)
            Text("EGP ${money(avg).substringBefore('.')}", color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (busiest != null) Text("Busiest day: ${busiest.key} ${ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} (${money(busiest.value).substringBefore('.')})", color = ink, style = MaterialTheme.typography.labelSmall)
    }
    if (ym == YearMonth.from(today)) {
        val forecast = now / today.dayOfMonth.coerceAtLeast(1) * ym.lengthOfMonth()
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp)) {
            Text("Month-end forecast", fontWeight = FontWeight.Bold)
            Text("EGP ${money(forecast).substringBefore('.')}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("If you keep spending EGP ${money(avg).substringBefore('.')} a day. Spent so far: ${money(now).substringBefore('.')}.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    run {
        val asc = sorted.reversed()
        fun catOf(m: YearMonth): Map<String, Double> =
            (purchases.filter { ymOf(it.purchaseDate) == m }.map { (it.category?.takeIf { c -> c.isNotBlank() } ?: "Other") to (it.amount - it.refunded) } +
                expenses.filter { ymOf(it.date) == m }.map { it.category.ifBlank { "Other" } to it.amount }).groupBy { it.first }.mapValues { e -> e.value.sumOf { it.second } }
        val maps = asc.map { catOf(it) }
        val cats = maps.flatMap { it.keys }.distinct().sortedByDescending { c -> maps.sumOf { it[c] ?: 0.0 } }.take(8)
        if (cats.isNotEmpty()) Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Categories by month", fontWeight = FontWeight.Bold)
            Column(Modifier.horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    Text("", Modifier.width(96.dp))
                    asc.forEach { m -> Text(mn(m), Modifier.width(76.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End) }
                }
                cats.forEach { c ->
                    Row {
                        Text(c, Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        maps.forEach { mp -> Text(money(mp[c] ?: 0.0).substringBefore('.'), Modifier.width(76.dp), style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.End) }
                    }
                }
            }
        }
    }
    if (sorted.size > 2) {
        val asc = sorted.reversed()
        val maxT = asc.maxOf { total(it) }.coerceAtLeast(1.0)
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, androidx.compose.foundation.shape.RoundedCornerShape(24.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("All picked months", fontWeight = FontWeight.Bold)
            asc.forEachIndexed { i, m ->
                val t = total(m)
                val prev = if (i > 0) total(asc[i - 1]) else 0.0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mn(m), Modifier.width(72.dp), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.weight(1f).height(14.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, androidx.compose.foundation.shape.RoundedCornerShape(7.dp))) {
                        Box(Modifier.fillMaxWidth((t / maxT).toFloat().coerceIn(0.02f, 1f)).height(14.dp).background(Color(0xFFF26B3A), androidx.compose.foundation.shape.RoundedCornerShape(7.dp)))
                    }
                    Text(money(t).substringBefore('.'), Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    Text(if (i > 0 && prev > 0) { val p = Math.round((t - prev) / prev * 100).toInt(); (if (p >= 0) "+" else "") + "$p%" } else "", Modifier.width(48.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
    }
    Text("Top merchant, average and busiest day are for ${mn(ym)} (the latest picked month).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
