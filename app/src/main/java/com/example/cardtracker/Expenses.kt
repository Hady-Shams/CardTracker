package com.example.cardtracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import java.time.LocalDate
import java.time.YearMonth

val CAT_COLORS = listOf(Color(0xFFF26B3A), Color(0xFF5B6CFF), Color(0xFFF7B731), Color(0xFF4CC9A0), Color(0xFFB39DDB), Color(0xFFE91E63), Color(0xFF26A69A), Color(0xFF8D6E63))
val FLAG_RED = Color(0xFFE53935)
val C_CREDIT = Color(0xFF5B6CFF)
val C_DEBIT = Color(0xFFF7B731)
val C_CASH = Color(0xFF4CC9A0)

internal fun ymOf(d: String): YearMonth? = runCatching { YearMonth.from(LocalDate.parse(d)) }.getOrNull()

/** One line in the combined list. */
data class Tx(val title: String, val type: String, val date: String, val amount: Double, val category: String, val purchase: Purchase?, val expense: Expense?) {
    /** Effective order key: manual drag rank when set, else date + tiebreak. */
    fun eff(): Double = purchase?.let { Calculator.pEff(it) } ?: expense?.let { e ->
        if (e.rank != 0.0) e.rank else runCatching { LocalDate.parse(e.date).toEpochDay().toDouble() + e.id * 1e-7 }.getOrDefault(0.0)
    } ?: 0.0
    fun hasPhoto(): Boolean = purchase?.photo != null || expense?.photo != null
    fun isArchived(): Boolean = purchase?.archived == true || expense?.archived == true
}

@Composable
fun CategoryPicker(selected: String?, onSelect: (String?) -> Unit) {
    val ctx = LocalContext.current
    val cats = Prefs.categories(ctx)
    Text("Category (none picked = automatic)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cats.forEach { c -> FilterChip(selected == c, { onSelect(if (selected == c) null else c) }, { Text(c) }) }
    }
}

@Composable
fun ExpensesPage(
    cards: List<Card>,
    summaries: List<CardSummary>,
    purchases: List<Purchase>,
    allPurchases: List<Purchase> = purchases,
    expenses: List<Expense>,
    budget: Double,
    onAdd: (String) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onEditPurchase: (Card, Purchase) -> Unit,
    onOpenCredit: () -> Unit,
    trashCount: Int = 0,
    markedCount: Int = 0,
    onOpenTrash: () -> Unit = {},
    onOpenMarked: () -> Unit = {},
    onTrashPurchase: (Purchase) -> Unit = {},
    onFlagPurchase: (Purchase) -> Unit = {},
    onTrashExpense: (Expense) -> Unit = {},
    onFlagExpense: (Expense) -> Unit = {},
    onSetCategory: (Purchase?, Expense?, String, Boolean) -> Unit = { _, _, _, _ -> },
    onAssignMerchant: (String, String) -> Unit = { _, _ -> },
    onRenameCategory: (String, String) -> Unit = { _, _ -> },
    onRemoveCategory: (String) -> Unit = {},
    recurring: List<Recurring> = emptyList(),
    income: List<Income> = emptyList(),
    onSaveIncome: (Income) -> Unit = {},
    onDeleteIncome: (Income) -> Unit = {},
    sortNewest: Boolean = true, onToggleSort: () -> Unit = {}, sum: SumState? = null,
    onRankPurchase: (Purchase, Double) -> Unit = { _, _ -> }, onRankExpense: (Expense, Double) -> Unit = { _, _ -> },
    onExportCsv: (YearMonth) -> Unit = {},
    investSlot: (@Composable () -> Unit)? = null
) {
    var showSafe by remember { mutableStateOf(false) }
    var showUpcoming by remember { mutableStateOf(false) }
    var ym by remember { mutableStateOf(YearMonth.now()) }
    var filter by remember { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }
    var pickMonth by remember { mutableStateOf(false) }
    var showCats by remember { mutableStateOf(false) }
    val ctx0 = LocalContext.current
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    var selDay by remember(ym) { mutableStateOf<Int?>(null) }
    val mp = purchases.filter { ymOf(it.purchaseDate) == ym }
    val me = expenses.filter { ymOf(it.date) == ym }
    val credit = mp.sumOf { it.amount - it.refunded }
    val debit = me.filter { it.type == "DEBIT" }.sumOf { it.amount }
    val cash = me.filter { it.type != "DEBIT" }.sumOf { it.amount }
    val total = credit + debit + cash
    fun pct(v: Double) = if (total > 0) Math.round(v / total * 100).toInt() else 0

    val cat = (mp.map { (it.category?.takeIf { c -> c.isNotBlank() } ?: "Other") to (it.amount - it.refunded) } +
        me.map { it.category.ifBlank { "Other" } to it.amount }).groupBy { it.first }
        .map { it.key to it.value.sumOf { p -> p.second } }.filter { it.second > 0 }.sortedByDescending { it.second }

    val all = (mp.map { p ->
        Tx(p.description.ifBlank { "No merchant" }, "CREDIT", p.purchaseDate, p.amount - p.refunded, p.category ?: "", p, null)
    } + me.map { e -> Tx(e.merchant.ifBlank { "No merchant" }, e.type, e.date, e.amount, e.category, null, e) })
        .sortedByDescending { it.date }
    androidx.compose.runtime.LaunchedEffect(ym, query, filter) { sum?.clear() }
    val monthAmounts = all.map { it.amount }
    val searching = query.isNotBlank()
    val q = query.trim().lowercase()
    val pool = if (!searching) all else (
        purchases.filter { p -> p.description.lowercase().contains(q) || (p.category ?: "").lowercase().contains(q) || (p.delayReason ?: "").lowercase().contains(q) || money(p.amount).contains(q) || p.amount.toString().contains(q) }
            .map { p -> Tx(p.description.ifBlank { "No merchant" }, "CREDIT", p.purchaseDate, p.amount - p.refunded, p.category ?: "", p, null) } +
        expenses.filter { e -> e.merchant.lowercase().contains(q) || e.category.lowercase().contains(q) || e.note.lowercase().contains(q) || money(e.amount).contains(q) || e.amount.toString().contains(q) }
            .map { e -> Tx(e.merchant.ifBlank { "No merchant" }, e.type, e.date, e.amount, e.category, null, e) }
        ).sortedByDescending { it.date }
    val shown = pool.filter { (filter == "ALL" || it.type == filter) && !it.isArchived() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Expenses Tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                EyeButton()
                OutlinedButton(onClick = { pickMonth = true }) {
                    Text("${ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${ym.year}  \u25BE")
                }
            }
        }
        val safeCard: @Composable () -> Unit = {
            SafeToSpendCard(
                SafeToSpend.compute(cards, allPurchases, expenses.filter { it.deletedAt == null }, recurring, income, java.time.LocalDate.now()),
                java.time.YearMonth.now().month.name.lowercase().replaceFirstChar { it.uppercase() },
                onClick = { showSafe = true }
            )
        }
        if (investSlot == null) safeCard() else {
            val homePager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 2 })
            // Page two matches page one's height exactly, so the card fills the page instead of
            // leaving a gap under it.
            val dens = androidx.compose.ui.platform.LocalDensity.current
            var pageH by remember { mutableStateOf(0.dp) }
            androidx.compose.foundation.pager.HorizontalPager(homePager, pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { pg ->
                if (pg == 0) {
                    Box(Modifier.onSizeChanged { pageH = with(dens) { it.height.toDp() } }) { safeCard() }
                } else {
                    Box(if (pageH > 0.dp) Modifier.height(pageH) else Modifier) { investSlot() }
                }
            }
            PagerDots(2, homePager.currentPage)
        }
        if (showSafe) androidx.compose.ui.window.Dialog(
            onDismissRequest = { showSafe = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Safe to spend", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { showSafe = false }) { Text("Close") }
                    }
                    SafeDetailContent(purchases, expenses.filter { it.deletedAt == null }, summaries, income, recurring, onSaveIncome, onDeleteIncome, allPurchases)
                }
            }
        }
        val upToday = java.time.LocalDate.now()
        val upcomingItems = Upcoming.list(cards, allPurchases, recurring, upToday)
        UpcomingCard(upcomingItems, upToday) { showUpcoming = true }
        if (showUpcoming) {
            // The Previous side starts at the first thing he actually recorded, so no empty months appear.
            val firstRecorded = (allPurchases.map { it.purchaseDate } + expenses.map { it.date })
                .mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }.minOrNull()
            UpcomingPage(upcomingItems, upToday, Upcoming.pastItems(cards, allPurchases, recurring, upToday, firstRecorded)) { showUpcoming = false }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search all expenses") },
            trailingIcon = { if (searching) TextButton(onClick = { query = "" }) { Text("Clear") } }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenMarked, modifier = Modifier.weight(1f)) {
                Box(Modifier.size(10.dp).background(FLAG_RED, RoundedCornerShape(5.dp)))
                Text("  Marked" + if (markedCount > 0) " ($markedCount)" else "")
            }
            OutlinedButton(onClick = onOpenTrash, modifier = Modifier.weight(1f)) { Text("Trash" + if (trashCount > 0) " ($trashCount)" else "") }
        }
        // total tile
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(28.dp)).padding(20.dp)
        ) {
            Text("Total spent", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodyMedium)
            Text("EGP ${amt(total)}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Credit + Debit + Cash", color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
        }
        // split tiles (tap to filter the list below)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Triple("Credit", credit, C_CREDIT) to "CREDIT", Triple("Debit", debit, C_DEBIT) to "DEBIT", Triple("Cash", cash, C_CASH) to "CASH").forEach { (t, key) ->
                val on = filter == key
                Column(
                    Modifier.weight(1f).background(t.third.copy(alpha = if (on) 1f else 0.85f), RoundedCornerShape(22.dp))
                        .clickable { filter = if (on) "ALL" else key }.padding(14.dp)
                ) {
                    Text(t.first, color = Color(0xFF1B1B1B), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(amtShort(t.second), color = Color(0xFF1B1B1B), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${pct(t.second)}% of total", color = Color(0xFF1B1B1B), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        // categories
        M3Card(Modifier.fillMaxWidth().clickable { showCats = true }, shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("By category", fontWeight = FontWeight.Bold)
                    if (cat.isEmpty()) Text("No spending this month", style = MaterialTheme.typography.bodySmall)
                    cat.take(6).forEachIndexed { i, (n, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(catColor(ctx0, n, Prefs.categories(ctx0)), RoundedCornerShape(5.dp)))
                            Text("  $n", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(money(v).substringBefore('.'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                val sum = cat.take(6).sumOf { it.second }
                androidx.compose.foundation.layout.Spacer(Modifier.width(16.dp))
                Canvas(Modifier.size(104.dp)) {
                    var a = -90f
                    val sw0 = 16.dp.toPx()
                    val inset = sw0 / 2f
                    cat.take(6).forEachIndexed { i, (_, v) ->
                        val sw = if (sum > 0) (v / sum * 360).toFloat() else 0f
                        drawArc(
                            catColor(ctx0, cat[i].first, Prefs.categories(ctx0)), a + 1, (sw - 2).coerceAtLeast(0.5f), false,
                            topLeft = Offset(inset, inset), size = Size(size.width - sw0, size.height - sw0),
                            style = Stroke(width = sw0, cap = StrokeCap.Butt)
                        )
                        a += sw
                    }
                }
            }
        }
        // credit link + quick add
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            M3Card(Modifier.weight(1f).clickable { onOpenCredit() }, shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Credit cards", fontWeight = FontWeight.Bold)
                    Text("Owed ${amtShort(summaries.sumOf { it.remaining })}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("See cards  >", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                }
            }
            Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(24.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Quick add", color = MaterialTheme.colorScheme.surface, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).clickable { onAdd("CASH") }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text("+ Cash", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).clickable { onAdd("DEBIT") }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text("+ Debit", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // budget
        if (budget > 0) {
            val spentNow = if (ym == YearMonth.now()) total else total
            val ratio = (spentNow / budget).toFloat()
            val col = when { ratio >= 1f -> MaterialTheme.colorScheme.error; ratio >= 0.8f -> MaterialTheme.colorScheme.primary; else -> C_CASH }
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Budget", fontWeight = FontWeight.Bold)
                        Text("${money(spentNow).substringBefore('.')} / ${money(budget).substringBefore('.')}", style = MaterialTheme.typography.bodySmall)
                    }
                    LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp), color = col, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    Text(
                        if (ratio >= 1f) "Over budget by ${money(spentNow - budget)}" else "${(ratio * 100).toInt()}% used, ${money(budget - spentNow)} left",
                        color = col, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        // list
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (searching) "Search results (${shown.size})" else if (filter == "ALL") "All transactions" else "${filter.lowercase().replaceFirstChar { it.uppercase() }} transactions", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleSort) { Text(if (sortNewest) "Newest first \u2193" else "Oldest first \u2191", style = MaterialTheme.typography.labelMedium) }
                if (filter != "ALL") TextButton(onClick = { filter = "ALL" }) { Text("Show all") }
                val dayKeys = shown.map { it.date }.distinct()
                if (dayKeys.size > 1) TextButton(onClick = { collapsed = if (collapsed.size >= dayKeys.size) emptySet() else dayKeys.toSet() }) {
                    Text(if (collapsed.size >= dayKeys.size) "Expand all" else "Collapse all")
                }
            }
        }
        if (shown.isEmpty()) Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        // daily bars for the month (shown list)
        val daysInMonth = ym.lengthOfMonth()
        val perDay = DoubleArray(daysInMonth + 1)
        shown.forEach { t -> runCatching { LocalDate.parse(t.date).dayOfMonth }.getOrNull()?.let { perDay[it] += t.amount } }
        val maxDay = perDay.max()
        if (maxDay > 0 && !searching) {
            val topDay = (1..daysInMonth).maxByOrNull { perDay[it] } ?: 1
            fun dlabel(d: Int): String {
                val dt = ym.atDay(d)
                return "${dt.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} $d ${ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }}"
            }
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Daily spending", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text(selDay?.let { "${dlabel(it)}:  EGP ${money(perDay[it]).substringBefore('.')}" } ?: "Tap a bar",
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = if (selDay != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val barCol = MaterialTheme.colorScheme.primary
                    val dimCol = barCol.copy(alpha = 0.45f)
                    Canvas(Modifier.fillMaxWidth().height(80.dp).padding(top = 8.dp).pointerInput(daysInMonth) {
                        detectTapGestures { pos ->
                            val slot = size.width.toFloat() / daysInMonth
                            val d = (pos.x / slot).toInt() + 1
                            selDay = if (d in 1..daysInMonth && d != selDay) d else null
                        }
                    }) {
                        val slot = size.width / daysInMonth
                        for (d in 1..daysInMonth) {
                            val h = (perDay[d] / maxDay * size.height).toFloat()
                            if (h > 0f) drawRect(if (selDay == null || selDay == d) barCol else dimCol, Offset((d - 1) * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$daysInMonth", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Highest day: ${dlabel(topDay)}, EGP ${money(perDay[topDay]).substringBefore('.')}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        // timeline grouped by day
        Text("Tap the name to open, the amount to sum.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, top = 2.dp))
        val days0 = shown.groupBy { it.date }
        val dayKeys = days0.keys.sorted().let { if (sortNewest) it.reversed() else it }
        val lineCol = MaterialTheme.colorScheme.outlineVariant
        // While a row is held, a local order copy moves instantly; one rank is saved when the finger lifts.
        val homeDrag = remember { androidx.compose.runtime.mutableStateMapOf<String, List<String>>() }
        val homeDragged = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
        fun txKey(t: Tx): String = t.purchase?.let { "P" + it.id } ?: ("E" + (t.expense?.id ?: 0))
        fun orderDay(base: List<Tx>, ord: List<String>): List<Tx> =
            base.sortedBy { t -> ord.indexOf(txKey(t)).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        dayKeys.forEach { date ->
            val baseTxs = days0[date]!!.sortedWith(compareBy({ if (sortNewest) -it.eff() else it.eff() }))
            val txs = homeDrag[date]?.let { orderDay(baseTxs, it) } ?: baseTxs
            val label = runCatching {
                val d = LocalDate.parse(date)
                "${d.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${d.dayOfMonth} ${d.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }}"
            }.getOrDefault(date)
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                Box(Modifier.width(22.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.fillMaxHeight().width(2.dp).background(lineCol))
                    Box(Modifier.padding(top = 4.dp).size(12.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)))
                }
                Column(Modifier.weight(1f).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val open = date !in collapsed
                    Row(Modifier.fillMaxWidth().clickable { collapsed = if (open) collapsed + date else collapsed - date }, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text((if (open) "\u25BE  " else "\u25B8  ") + label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text(amt(txs.sumOf { it.amount }) + if (!open) "  (${txs.size})" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (open) txs.forEach { tx ->
                        key(txKey(tx)) {
                        val tcol = when (tx.type) { "CREDIT" -> C_CREDIT; "DEBIT" -> C_DEBIT; else -> C_CASH }
                        val flagged = tx.purchase?.flagged == true || tx.expense?.flagged == true
                        ReorderBox(onStep = { d ->
                            val cur = homeDrag[date]?.let { orderDay(baseTxs, it) } ?: baseTxs
                            val i = cur.indexOfFirst { txKey(it) == txKey(tx) }
                            val j = i + d
                            if (i >= 0 && j in cur.indices) {
                                val o = cur.map { txKey(it) }.toMutableList()
                                o.add(j, o.removeAt(i))
                                homeDrag[date] = o
                                homeDragged[date] = txKey(tx)
                            }
                        }, onDrop = {
                            val o = homeDrag.remove(date)
                            val dk = homeDragged.remove(date)
                            if (o != null && dk != null) {
                                val byKey = baseTxs.associateBy { txKey(it) }
                                val others = o.filter { it != dk }.mapNotNull { byKey[it] }
                                val to = o.indexOf(dk)
                                val moved = byKey[dk]
                                if (moved != null && to >= 0) {
                                    val r = rankBetween(others.getOrNull(to - 1)?.eff(), others.getOrNull(to)?.eff(), sortNewest)
                                    if (r != moved.eff()) moved.purchase?.let { onRankPurchase(it, r) } ?: moved.expense?.let { onRankExpense(it, r) }
                                }
                            }
                        }) {
                            SwipeTxRow(
                                flagged = flagged,
                                onClick = {
                                    if (tx.expense != null) onEditExpense(tx.expense)
                                    else tx.purchase?.let { p -> cards.firstOrNull { it.id == p.cardId }?.let { c -> onEditPurchase(c, p) } }
                                },
                                onTrash = { if (tx.expense != null) onTrashExpense(tx.expense) else tx.purchase?.let(onTrashPurchase) },
                                onFlag = { if (tx.expense != null) onFlagExpense(tx.expense) else tx.purchase?.let(onFlagPurchase) }
                            ) {
                                Box(Modifier.size(10.dp).background(tcol, RoundedCornerShape(5.dp)))
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    Text(tx.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(
                                        tx.type.lowercase().replaceFirstChar { it.uppercase() } + (if (tx.category.isNotBlank()) " | ${tx.category}" else "") + (if (tx.hasPhoto()) " | \uD83D\uDCF7" else ""),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                                if (Analytics.isUnusual(tx.amount, monthAmounts)) {
                                    Text("Unusual", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF3A2800),
                                        modifier = Modifier.background(Color(0xFFFFB020), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
                                    androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                                }
                                SumAmount(amt(tx.amount), txKey(tx), sum, tx.amount, MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        }
                    }
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
    }
    if (showCats) CategoriesScreen(ym, purchases, expenses, onSetCategory, onAssignMerchant, onRenameCategory, onRemoveCategory) { showCats = false }
    if (pickMonth) MonthPickerDialog(ym, onPick = { ym = it; pickMonth = false }, onDismiss = { pickMonth = false })
}

@Composable
fun ExpenseDialog(initial: Expense?, defaultType: String, presetDebitId: Int? = null, debitCards: List<DebitCard> = emptyList(), onDismiss: () -> Unit, onSave: (Expense) -> Unit, onDelete: (() -> Unit)?, onArchive: (() -> Unit)? = null, sourceText: String? = null, sourceLoading: Boolean = false, lockType: Boolean = false) {
    var amount by remember { mutableStateOf(initial?.amount?.let { fmt2(it) } ?: "") }
    var merchant by remember { mutableStateOf(initial?.merchant ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var type by remember { mutableStateOf(initial?.type ?: defaultType) }
    var cat by remember { mutableStateOf(initial?.category?.takeIf { it.isNotBlank() }) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var flagged by remember { mutableStateOf(initial?.flagged ?: false) }
    var debitCardId by remember { mutableStateOf(initial?.debitCardId ?: presetDebitId) }
    var photo by remember { mutableStateOf(initial?.photo) }
    var error by remember { mutableStateOf(false) }
    var currency by remember { mutableStateOf("EGP") }
    var rate by remember { mutableStateOf("1") }
    var scanMsg by remember { mutableStateOf<String?>(null) }
    val dlgCtx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New expense" else "Edit expense") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Merchant name", merchant) { merchant = it }
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                if (initial == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(currency, { currency = it.uppercase().take(4) }, label = { Text("Currency") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(rate, { rate = it }, label = { Text("Rate to EGP") }, modifier = Modifier.weight(1f), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                    if (currency.trim().uppercase() != "EGP") Text("Saved in EGP: amount x rate. The original stays in the note.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!lockType) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(type == "CASH", { type = "CASH" }, { Text("Cash") })
                    FilterChip(type == "DEBIT", { type = "DEBIT" }, { Text("Debit") })
                }
                if (!lockType && type == "DEBIT" && debitCards.isNotEmpty()) {
                    Text("Debit card", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(debitCardId == null, { debitCardId = null }, { Text("None") })
                        debitCards.forEach { c -> FilterChip(debitCardId == c.id, { debitCardId = c.id }, { Text(c.name + (c.last4?.let { " $it" } ?: "")) }) }
                    }
                }
                DateField("Date", date, false) { date = it }
                CategoryPicker(cat) { cat = it }
                Field("Notes (optional)", note) { note = it }
                PhotoField(photo) { photo = it }
                if (initial == null) {
                    OutlinedButton(onClick = {
                        val ph = photo
                        if (ph == null) scanMsg = "Add a receipt photo first, then scan it"
                        else {
                            scanMsg = "Reading the receipt..."
                            ReceiptOcr.scanStoredPhoto(dlgCtx, ph) { a, m ->
                                if (a != null) amount = fmt2(a)
                                if (m != null && merchant.isBlank()) merchant = m
                                scanMsg = if (a == null && m == null) "Could not read the receipt - type the details" else "Filled from the receipt - please check"
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Scan receipt (auto-fill from photo)") }
                    scanMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Mark this expense (red)")
                    Switch(flagged, { flagged = it })
                }
                if (error) Text("Please check the amount and date", color = MaterialTheme.colorScheme.error)
                if (initial != null) {
                    HorizontalDivider()
                    Text("Source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when {
                        initial.smsBody != null -> Text(initial.smsBody, style = MaterialTheme.typography.bodySmall)
                        initial.smsKey != null && sourceLoading -> Text("Looking for the original SMS on the phone...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        initial.smsKey != null && sourceText != null -> Text(sourceText, style = MaterialTheme.typography.bodySmall)
                        initial.smsKey != null -> Text("Imported from SMS; the message is no longer on the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> Text("Added manually - no source.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                if (onArchive != null) TextButton(onClick = onArchive) { Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.toDoubleOrNull()
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (a == null || a <= 0 || d == null) error = true
                else {
                    val (egpAmt, suffix) = if (initial == null) Analytics.toEgp(a, currency, rate.toDoubleOrNull() ?: 1.0) else a to null
                    val finalNote = if (suffix != null) (note.trim() + " " + suffix).trim() else note.trim()
                    onSave(Expense(id = initial?.id ?: 0, amount = egpAmt, date = d.toString(), merchant = merchant.trim(), category = cat ?: "", type = type, note = finalNote, smsKey = initial?.smsKey, deletedAt = initial?.deletedAt, flagged = flagged, debitCardId = if (type == "DEBIT") debitCardId else null, photo = photo))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun OwedDialog(card: Card, current: Double, default: Double, overridden: Boolean, onSave: (Double?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(fmt2(current)) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Owed - ${card.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Available = limit (${money(card.creditLimit)}) minus this amount.", style = MaterialTheme.typography.bodySmall)
                Field("Owed amount", text, KeyboardType.Decimal) { text = it }
                Text("Calculated from purchases: ${money(default)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (overridden) OutlinedButton(onClick = { onSave(null) }) { Text("Reset to default") }
                if (error) Text("Enter a number", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = text.toDoubleOrNull()
                if (v == null || v < 0) error = true else onSave(if (Math.abs(v - default) < 0.005) null else v)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Settings blocks added in 8.0: theme, categories, learned rules. */
@Composable
fun AppearanceAndCategories(onThemeChanged: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var dark by remember { mutableStateOf(Prefs.dark(ctx)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Dark mode", style = MaterialTheme.typography.titleMedium)
            Text("On by default. Turn off for the light theme.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(dark, { dark = it; Prefs.setDark(ctx, it); onThemeChanged(it) })
    }
    HorizontalDivider()
}

@Composable
fun MarkedDialog(marked: List<Purchase>, cards: List<Card>, onOpen: (Card, Purchase) -> Unit, onUnmark: (Purchase) -> Unit, onDismiss: () -> Unit,
                 markedExpenses: List<Expense> = emptyList(), onOpenExpense: (Expense) -> Unit = {}, onUnmarkExpense: (Expense) -> Unit = {}) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Marked items (${marked.size + markedExpenses.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (marked.isEmpty() && markedExpenses.isEmpty()) Text("Nothing marked. Swipe a row to the right to mark it.")
                markedExpenses.sortedByDescending { it.date }.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().background(FLAG_RED.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                            .clickable { onOpenExpense(e) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.fillMaxHeight().width(5.dp).background(FLAG_RED, RoundedCornerShape(3.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(e.merchant.ifBlank { "No merchant" }, fontWeight = FontWeight.SemiBold)
                            Text("${e.date} | ${e.type.lowercase().replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(e.amount), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { onUnmarkExpense(e) }) { Text("Unmark", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
                marked.sortedByDescending { it.purchaseDate }.forEach { p ->
                    val card = cards.firstOrNull { it.id == p.cardId }
                    Row(
                        Modifier.fillMaxWidth().background(FLAG_RED.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                            .clickable { if (card != null) onOpen(card, p) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.fillMaxHeight().width(5.dp).background(FLAG_RED, RoundedCornerShape(3.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(p.description.ifBlank { "No merchant" }, fontWeight = FontWeight.SemiBold)
                            Text("${p.purchaseDate} | ${card?.name ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(p.amount - p.refunded), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { onUnmark(p) }) { Text("Unmark", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}


/** Pick a month and a year directly. */
@Composable
fun MonthPickerDialog(current: YearMonth, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit) {
    var year by remember { mutableStateOf(current.year) }
    val names = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose month") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { year-- }) { Text("<") }
                    Text("$year", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { year++ }) { Text(">") }
                }
                names.chunked(3).forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { c, n ->
                            val m = r * 3 + c + 1
                            val on = year == current.year && m == current.monthValue
                            FilterChip(on, { onPick(YearMonth.of(year, m)) }, { Text(n, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }, Modifier.weight(1f))
                        }
                    }
                }
                TextButton(onClick = { onPick(YearMonth.now()) }) { Text("This month") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** A transaction row: drag right to mark, drag left to move to Trash (same as the Credit page). */
@Composable
fun SwipeTxRow(flagged: Boolean, onClick: () -> Unit, onTrash: () -> Unit, onFlag: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    var off by remember { mutableStateOf(0f) }
    var w by remember { mutableStateOf(1) }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().clip(shape).onSizeChanged { w = it.width.coerceAtLeast(1) }) {
        if (off != 0f) {
            Row(
                Modifier.matchParentSize().background(if (off < 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 16.dp),
                horizontalArrangement = if (off < 0) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ready = kotlin.math.abs(off) > w * 0.55f
                Text(
                    (if (off < 0) "Move to Trash" else if (flagged) "Remove mark" else "Mark") + if (ready) "  - release" else "  - keep dragging",
                    color = if (off < 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .offset { androidx.compose.ui.unit.IntOffset(off.toInt(), 0) }
                .pointerInput(flagged) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (off < -w * 0.55f) onTrash() else if (off > w * 0.55f) onFlag()
                            off = 0f
                        },
                        onDragCancel = { off = 0f },
                        onHorizontalDrag = { change, d -> change.consume(); off = (off + d).coerceIn(-w * 0.9f, w * 0.9f) }
                    )
                }
                .background(if (flagged) FLAG_RED.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                .clickable { onClick() }.padding(vertical = 10.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (flagged) {
                Box(Modifier.fillMaxHeight().width(5.dp).background(FLAG_RED, RoundedCornerShape(3.dp)))
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            }
            content()
        }
    }
}
