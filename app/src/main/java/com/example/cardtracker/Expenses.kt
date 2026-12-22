package com.example.cardtracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.toArgb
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

/** The seven fixed mark colours. The eighth slot in the picker is the colour wheel. */
val MARK_PALETTE = listOf(
    0xFFE53935.toInt(), 0xFFF26B3A.toInt(), 0xFFF7B731.toInt(), 0xFF4CC9A0.toInt(),
    0xFF2BC4C4.toInt(), 0xFF5B6CFF.toInt(), 0xFFA06CFF.toInt()
)

/** Hue ring for the wheel slot and the free picker. */
val MARK_WHEEL_COLORS = listOf(Color.Red, Color.Magenta, Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color.Red)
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
    markColors: Map<String, Int> = emptyMap(),
    typeColors: Map<String, Int> = emptyMap(),
    onTypeColorsChanged: () -> Unit = {},
    onOpenArchived: () -> Unit = {},
    archivedCount: Int = 0,
    onOpenAllExpenses: () -> Unit = {},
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
        val safeNow = SafeToSpend.compute(cards, allPurchases, expenses.filter { it.deletedAt == null }, recurring, income, java.time.LocalDate.now())
        TotalSpentCard(total = total, budget = budget, safe = safeNow.safe, onClick = { showSafe = true })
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
            val chipPad = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)
            OutlinedButton(onClick = onOpenMarked, modifier = Modifier.weight(1f), contentPadding = chipPad) {
                Box(Modifier.size(10.dp).background(FLAG_RED, RoundedCornerShape(5.dp)))
                Text("  Marked" + if (markedCount > 0) " ($markedCount)" else "", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(onClick = onOpenTrash, modifier = Modifier.weight(1f), contentPadding = chipPad) {
                Text("Trash" + if (trashCount > 0) " ($trashCount)" else "", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(onClick = onOpenArchived, modifier = Modifier.weight(1f), contentPadding = chipPad) {
                Text("Archived" + if (archivedCount > 0) " ($archivedCount)" else "", maxLines = 1, style = MaterialTheme.typography.labelMedium)
            }
        }
        // split tiles (tap to filter the list below)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Credit", credit, "CREDIT"),
                Triple("Debit", debit, "DEBIT"),
                Triple("Cash", cash, "CASH")
            ).forEach { (name, amount, type) ->
                val on = filter == type
                val tile = typeColorOf(typeColors, type)
                val ink = inkOn(tile)
                Column(
                    Modifier.weight(1f).background(tile.copy(alpha = if (on) 1f else 0.85f), RoundedCornerShape(22.dp))
                        .clickable { filter = if (on) "ALL" else type }.padding(14.dp)
                ) {
                    Text(name, color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(amtShort(amount), color = ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(if (UiState.hideAmounts) "\u2022\u2022\u2022" else "${pct(amount)}% of total", color = ink, style = MaterialTheme.typography.labelSmall)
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
                            Text(amtShort(v), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text(selDay?.let { "${dlabel(it)}:  EGP ${amtShort(perDay[it])}" } ?: "Tap a bar",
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
                    Text("Highest day: ${dlabel(topDay)}, EGP ${amtShort(perDay[topDay])}",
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
                        val tcol = typeColorOf(typeColors, tx.type)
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
                                flagColor = Color(markColors[txKey(tx)] ?: MARK_RED),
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
    if (pickMonth) MonthPickerDialog(ym, onPick = { ym = it; pickMonth = false }, onDismiss = { pickMonth = false }, onHistory = { pickMonth = false; onOpenAllExpenses() })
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

    fun submit() {
        val a = amount.toDoubleOrNull()
        val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
        if (a == null || a <= 0 || d == null) error = true
        else {
            val (egpAmt, suffix) = if (initial == null) Analytics.toEgp(a, currency, rate.toDoubleOrNull() ?: 1.0) else a to null
            val finalNote = if (suffix != null) (note.trim() + " " + suffix).trim() else note.trim()
            onSave(Expense(id = initial?.id ?: 0, amount = egpAmt, date = d.toString(), merchant = merchant.trim(), category = cat ?: "", type = type, note = finalNote, smsKey = initial?.smsKey, deletedAt = initial?.deletedAt, flagged = flagged, debitCardId = if (type == "DEBIT") debitCardId else null, photo = photo))
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().imePadding().padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.BottomCenter) {
            Surface(
                Modifier.fillMaxWidth().fillMaxHeight(0.96f),
                shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.fillMaxSize()) {
                    Text(
                        if (initial == null) "New expense" else "Edit expense",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)
                    )
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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
                        NoteField(note) { note = it }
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
                        Spacer(Modifier.height(8.dp))
                    }
                    HorizontalDivider()
                    // Cancel and Save stay pinned here, above the keyboard, so a save never needs a scroll.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = { submit() }) { Text("Save") }
                    }
                }
            }
        }
    }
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

/** Marked items as a full page, shaped like the trash page: one list across Credit, Debit and Cash. */
@Composable
fun MarkedPage(
    marked: List<Purchase>, cards: List<Card>,
    onOpen: (Card, Purchase) -> Unit, onUnmark: (Purchase) -> Unit,
    onDismiss: () -> Unit,
    markedExpenses: List<Expense> = emptyList(),
    onOpenExpense: (Expense) -> Unit = {},
    onUnmarkExpense: (Expense) -> Unit = {},
    onColorsChanged: () -> Unit = {},
    typeColors: Map<String, Int> = emptyMap(),
    onTypeColorsChanged: () -> Unit = {}
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var colors by remember { mutableStateOf(Prefs.markColors(ctx)) }
    var paletteFor by remember { mutableStateOf<String?>(null) }
    var wheelFor by remember { mutableStateOf<String?>(null) }
    var onlyColor by remember { mutableStateOf<Int?>(null) }
    var onlyType by remember { mutableStateOf("ALL") }
    var q by remember { mutableStateOf("") }
    fun typeOfExpense(e: Expense) = if (e.type == "DEBIT") "DEBIT" else "CASH"
    fun colorOf(k: String): Color = Color(colors[k] ?: MARK_RED)
    val allKeys = markedExpenses.map { "E" + it.id } + marked.map { "P" + it.id }
    val inUse = allKeys.map { colors[it] ?: MARK_RED }.distinct().sorted()
    val search = q.trim().lowercase()
    fun hit(text: String, amount: Double, date: String) =
        search.isEmpty() || text.lowercase().contains(search) || date.contains(search) || money(amount).contains(search)
    val shownExpenses = markedExpenses.filter {
        (onlyColor == null || (colors["E" + it.id] ?: MARK_RED) == onlyColor) &&
            (onlyType == "ALL" || onlyType == typeOfExpense(it)) && hit(it.merchant, it.amount, it.date)
    }.sortedByDescending { it.date }
    val shownPurchases = marked.filter {
        (onlyColor == null || (colors["P" + it.id] ?: MARK_RED) == onlyColor) &&
            (onlyType == "ALL" || onlyType == "CREDIT") && hit(it.description, it.amount - it.refunded, it.purchaseDate)
    }.sortedByDescending { it.purchaseDate }
    val shownTotal = shownExpenses.sumOf { it.amount } + shownPurchases.sumOf { it.amount - it.refunded }
    val count = marked.size + markedExpenses.size
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ArchiveHeader("Marked" + if (count > 0) " ($count)" else "", onDismiss)
                OutlinedTextField(
                    value = q, onValueChange = { q = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
                    placeholder = { Text("Search marked") },
                    trailingIcon = { if (q.isNotEmpty()) TextButton(onClick = { q = "" }) { Text("Clear") } }
                )
                // The type filter is always here, even with nothing marked, so the three pages match.
                TypeChips(
                    selected = onlyType,
                    counts = mapOf(
                        "CREDIT" to marked.size,
                        "DEBIT" to markedExpenses.count { typeOfExpense(it) == "DEBIT" },
                        "CASH" to markedExpenses.count { typeOfExpense(it) == "CASH" }
                    ),
                    colors = typeColors,
                    onSelect = { onlyType = it },
                    onColorsChanged = onTypeColorsChanged
                )
                if (count == 0) {
                    Text("Nothing marked. Swipe a row to the right on Home to mark it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (onlyColor == null) "All marked" else "One colour", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(amt(shownTotal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    // One chip per colour in use; tapping the active chip clears the filter.
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        inUse.forEach { c ->
                            val on = onlyColor == c
                            Row(
                                Modifier.clip(RoundedCornerShape(20.dp))
                                    .background(if (on) Color(c).copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { onlyColor = if (on) null else c }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(10.dp).background(Color(c), RoundedCornerShape(5.dp)))
                                Text("  " + allKeys.count { (colors[it] ?: MARK_RED) == c }, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (count > 0 && shownExpenses.isEmpty() && shownPurchases.isEmpty()) {
                    Text("Nothing here matches.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shownExpenses.forEach { e ->
                    androidx.compose.runtime.key("me" + e.id) {
                        SwipeToUnmark(onUnmark = { onUnmarkExpense(e) }) {
                            MarkedRow(
                                color = colorOf("E" + e.id),
                                title = e.merchant.ifBlank { "No merchant" },
                                sub = amt(e.amount) + " \u2022 " + e.date + " \u2022 " + e.type.lowercase().replaceFirstChar { it.uppercase() } + " expense",
                                onOpen = { onOpenExpense(e) },
                                onUnmark = { onUnmarkExpense(e) },
                                onDot = { paletteFor = "E" + e.id }
                            )
                        }
                    }
                }
                shownPurchases.forEach { p ->
                    androidx.compose.runtime.key("mp" + p.id) {
                        val card = cards.firstOrNull { it.id == p.cardId }
                        SwipeToUnmark(onUnmark = { onUnmark(p) }) {
                            MarkedRow(
                                color = colorOf("P" + p.id),
                                title = p.description.ifBlank { "No merchant" },
                                sub = amt(p.amount - p.refunded) + " \u2022 " + p.purchaseDate + " \u2022 " + (card?.label ?: ""),
                                onOpen = { if (card != null) onOpen(card, p) },
                                onUnmark = { onUnmark(p) },
                                onDot = { paletteFor = "P" + p.id }
                            )
                        }
                    }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(80.dp))
            }
        }
    }
    paletteFor?.let { k ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { paletteFor = null },
            title = { Text("Mark colour") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cur = colors[k] ?: MARK_RED
                    fun pick(c: Int) {
                        Prefs.setMarkColor(ctx, k, c)
                        colors = Prefs.markColors(ctx)
                        paletteFor = null
                        onColorsChanged()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MARK_PALETTE.take(4).forEach { c -> MarkSwatch(c, cur == c) { pick(c) } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MARK_PALETTE.drop(4).forEach { c -> MarkSwatch(c, cur == c) { pick(c) } }
                        // Eighth slot: the wheel, which opens the free picker.
                        Box(
                            Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(androidx.compose.ui.graphics.Brush.sweepGradient(MARK_WHEEL_COLORS))
                                .clickable { wheelFor = k; paletteFor = null },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!MARK_PALETTE.contains(cur)) {
                                Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(cur)))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { paletteFor = null }) { Text("Close") } }
        )
    }
    wheelFor?.let { k ->
        FreeColourDialog(
            initial = Color(colors[k] ?: MARK_RED),
            onPick = { c ->
                Prefs.setMarkColor(ctx, k, c.toArgb())
                colors = Prefs.markColors(ctx)
                wheelFor = null
                onColorsChanged()
            },
            onDismiss = { wheelFor = null }
        )
    }
}

/** One fixed colour in the picker, ringed when it is the item's colour. */
@Composable
fun MarkSwatch(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(if (selected) 32.dp else 38.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(color)))
    }
}

/** Hue and brightness wheel for a free mark colour. */
@Composable
fun FreeColourDialog(initial: Color, onPick: (Color) -> Unit, onDismiss: () -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
    var hue by remember { mutableStateOf(hsv[0]) }
    var sat by remember { mutableStateOf(hsv[1]) }
    var bright by remember { mutableStateOf(hsv[2].coerceIn(0.15f, 1f)) }
    val picked = Color.hsv(hue, sat, bright)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(
                    Modifier.size(220.dp).pointerInput(Unit) {
                        fun take(x: Float, y: Float) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = x - cx
                            val dy = y - cy
                            val maxR = size.width / 2f
                            sat = (kotlin.math.hypot(dx, dy) / maxR).coerceIn(0f, 1f)
                            hue = ((Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()) + 360.0) % 360.0).toFloat()
                        }
                        detectDragGestures(
                            onDragStart = { take(it.x, it.y) },
                            onDrag = { change, _ -> change.consume(); take(change.position.x, change.position.y) }
                        )
                    }
                ) {
                    val rad = size.minDimension / 2f
                    drawCircle(androidx.compose.ui.graphics.Brush.sweepGradient(MARK_WHEEL_COLORS), radius = rad, center = center)
                    drawCircle(
                        androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center = center, radius = rad),
                        radius = rad, center = center
                    )
                    if (bright < 1f) drawCircle(Color.Black.copy(alpha = 1f - bright), radius = rad, center = center)
                    val a = Math.toRadians(hue.toDouble())
                    val rr = sat * rad
                    drawCircle(
                        Color.White, radius = 9.dp.toPx(),
                        center = Offset(center.x + (kotlin.math.cos(a) * rr).toFloat(), center.y + (kotlin.math.sin(a) * rr).toFloat()),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
                androidx.compose.material3.Slider(value = bright, onValueChange = { bright = it }, valueRange = 0.15f..1f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(picked))
                    Text("Drag to pick", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(picked) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** One marked row: the item, its detail line, and the two ways off the list. */
@Composable
private fun MarkedRow(color: Color, title: String, sub: String, onOpen: () -> Unit, onUnmark: () -> Unit, onDot: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
            .clickable { onOpen() }.padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(20.dp).clickable { onDot() }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(color, RoundedCornerShape(5.dp)))
            }
            Text(title, fontWeight = FontWeight.SemiBold)
        }
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onOpen) { Text("Open") }
            TextButton(onClick = onUnmark) { Text("Unmark", color = color) }
        }
    }
}

/** Swipe a marked row to the left to take the mark off, the way Home swipes to put one on. */
@Composable
private fun SwipeToUnmark(onUnmark: () -> Unit, content: @Composable () -> Unit) {
    var off by remember { mutableStateOf(0f) }
    var w by remember { mutableStateOf(1) }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().clip(shape).onSizeChanged { w = it.width.coerceAtLeast(1) }) {
        if (off != 0f) {
            Row(
                Modifier.matchParentSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                val ready = kotlin.math.abs(off) > w * 0.55f
                Text("Unmark" + if (ready) "  - release" else "  - keep dragging", color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .offset { androidx.compose.ui.unit.IntOffset(off.toInt(), 0) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (off < -w * 0.55f) onUnmark(); off = 0f },
                        onDragCancel = { off = 0f },
                        onHorizontalDrag = { change, d -> change.consume(); off = (off + d).coerceIn(-w * 0.9f, 0f) }
                    )
                }
        ) { content() }
    }
}

/** Pick a month and a year directly. The header row holds the History button instead of a title. */
@Composable
fun MonthPickerDialog(current: YearMonth, onPick: (YearMonth) -> Unit, onDismiss: () -> Unit, onHistory: () -> Unit) {
    var year by remember { mutableStateOf(current.year) }
    val names = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onHistory,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    ListIcon(MaterialTheme.colorScheme.primary, 16)
                    Spacer(Modifier.width(8.dp))
                    Text("History", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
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
fun SwipeTxRow(flagged: Boolean, onClick: () -> Unit, onTrash: () -> Unit, onFlag: () -> Unit, flagColor: Color = FLAG_RED, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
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
                .background(if (flagged) flagColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                .clickable { onClick() }.padding(vertical = 10.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (flagged) {
                Box(Modifier.fillMaxHeight().width(5.dp).background(flagColor, RoundedCornerShape(3.dp)))
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
            }
            content()
        }
    }
}
