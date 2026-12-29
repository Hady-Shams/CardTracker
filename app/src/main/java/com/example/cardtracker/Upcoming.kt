package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One payment that is coming up: a credit card bill or a recurring payment. */
data class UpcomingItem(val date: LocalDate, val label: String, val amount: Double, val recurring: Boolean, val key: String = "")

object Upcoming {
    /**
     * Unpaid credit bills per card and pay date, plus recurring payments, soonest first.
     * No horizon: everything from today on is returned, however far away, and the page groups it.
     */
    fun list(cards: List<Card>, purchases: List<Purchase>, recurring: List<Recurring>, today: LocalDate): List<UpcomingItem> {
        val bills = cards.flatMap { c ->
            Calculator.monthly(c, purchases, false).map { UpcomingItem(it.date, c.label, it.amount, false, "b:" + c.id) }
        }
        // A card normally has one bill a month; if a short cycle ever gives it two, the extra one
        // needs its own key so the saved order can tell them apart.
        val perMonth = bills.groupBy { it.key + "@" + YearMonth.from(it.date) }
        val keyed = bills.map { b ->
            val clash = (perMonth[b.key + "@" + YearMonth.from(b.date)]?.size ?: 0) > 1
            if (clash) b.copy(key = b.key + ":" + b.date) else b
        }
        val rec = recurring.map { r -> UpcomingItem(nextOccurrence(r, today), r.name, r.amount, true, "r:" + r.id) }
        return (keyed + rec).sortedWith(compareBy({ it.date }, { it.label }))
    }

    /**
     * The mirror of [list] for months that already went by: bills already paid and recurring payments
     * already taken, newest first. Bounded to [monthsBack] months so it stays cheap.
     */
    fun pastItems(cards: List<Card>, purchases: List<Purchase>, recurring: List<Recurring>, today: LocalDate, since: LocalDate? = null): List<UpcomingItem> {
        val cutoff = YearMonth.from(today).atDay(1)
        // Nothing before the first thing he actually recorded, so no empty months are listed.
        val floor = since ?: purchases.mapNotNull { runCatching { LocalDate.parse(it.purchaseDate) }.getOrNull() }.minOrNull() ?: cutoff
        val bills = cards.flatMap { c ->
            Calculator.monthly(c, purchases, true)
                .filter { it.paid && it.date.isBefore(cutoff) && !it.date.isBefore(floor) }
                .map { UpcomingItem(it.date, c.label, it.amount, false, "b:" + c.id + ":" + it.date) }
        }
        val rec = recurring.flatMap { r ->
            val out = mutableListOf<UpcomingItem>()
            var d = nextOccurrence(r, today)
            while (true) {
                d = if (r.yearly) d.minusYears(1) else d.minusMonths(1)
                if (d.isBefore(floor)) break
                if (d.isBefore(cutoff)) out += UpcomingItem(d, r.name, r.amount, true, "r:" + r.id + ":" + d)
            }
            out
        }
        return (bills + rec).sortedByDescending { it.date }
    }

    /**
     * One month's rows in the order he arranged: the saved sequence first, then anything new by date
     * and label. A row that disappears keeps no place, and a new one never pushes an arranged row.
     */
    fun arrange(list: List<UpcomingItem>, saved: List<String>): List<UpcomingItem> {
        val pos = saved.withIndex().associate { (i, k) -> k to i }
        return list.sortedWith(compareBy({ pos[it.key] ?: Int.MAX_VALUE }, { it.date }, { it.label }))
    }

    /** This month = everything up to the end of the current month, today and any overdue item included. */
    fun isThisMonth(i: UpcomingItem, today: LocalDate) = !i.date.isAfter(YearMonth.from(today).atEndOfMonth())

    /** Everything after this month, which the page splits by month. */
    fun isLater(i: UpcomingItem, today: LocalDate) = !isThisMonth(i, today)
}

private fun dayText(d: LocalDate, today: LocalDate): String = when {
    d.isBefore(today) -> "Overdue ($d)"
    d == today -> "Today"
    d == today.plusDays(1) -> "Tomorrow"
    else -> d.toString()
}

private val MONTH_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** Home card under Safe to Spend: the This Month total. Tap opens the full page. */
@Composable
fun UpcomingCard(items: List<UpcomingItem>, today: LocalDate, onClick: () -> Unit) {
    val monthTotal = items.filter { Upcoming.isThisMonth(it, today) }.sumOf { it.amount }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(26.dp))
            .clickable { onClick() }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("UPCOMING", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("This Month", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(amt(monthTotal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text("Tap to see all", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The full Upcoming page, shown as a full-screen dialog from the Home card. */
@Composable
fun UpcomingPage(items: List<UpcomingItem>, today: LocalDate, past: List<UpcomingItem> = emptyList(), onClose: () -> Unit) {
    val sum = rememberSum()
    SumBackHandler(sum)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var previous by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (previous) "Previous" else "Upcoming", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                    UpcomingSwitch(previous) { previous = it }
                    if (!previous) {
                        Text("Tap an amount to sum it. Long-press a row to move it inside its month.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val month = items.filter { Upcoming.isThisMonth(it, today) }
                        val later = items.filter { Upcoming.isLater(it, today) }
                        // This Month can hold overdue rows from an earlier month; its reset belongs to the
                        // current month only, so an earlier month keeps the order he gave it.
                        Section("This Month", month, today, sum, ctx, listOf(YearMonth.from(today)))
                        if (later.isNotEmpty()) {
                            Text("Later", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            later.groupBy { YearMonth.from(it.date) }.toSortedMap().forEach { (ym, list) ->
                                androidx.compose.runtime.key(ym) { Section(MONTH_TITLE.format(ym), list, today, sum, ctx, listOf(ym)) }
                            }
                        }
                    } else {
                        Text("Months that already went by, newest first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val byYear = past.groupBy { it.date.year }.toSortedMap(compareByDescending { it })
                        if (byYear.isEmpty()) Text("Nothing in the past yet.", style = MaterialTheme.typography.bodySmall)
                        val yTog = remember { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }
                        byYear.forEach { (year, list) ->
                            val yOpen = yTog[year] ?: (year == byYear.keys.first())
                            ArchiveBar(yOpen, year.toString(), list.size, 0.dp, 0.dp) { yTog[year] = !yOpen }
                            if (yOpen) {
                                list.groupBy { YearMonth.from(it.date) }.toSortedMap(compareByDescending { it }).forEach { (ym, ml) ->
                                    androidx.compose.runtime.key(ym) { Section(MONTH_TITLE.format(ym), ml, today, sum, ctx, listOf(ym), reorder = false) }
                                }
                            }
                        }
                    }
                    Text("Credit bills are the unpaid amounts per card and pay date. Recurring payments come from the Plan page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(80.dp))
                }
                SumBar(sum, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            }
        }
    }
}

/** Upcoming / Previous, the two sides of the page. */
@Composable
private fun UpcomingSwitch(previous: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(3.dp)) {
        listOf("Upcoming", "Previous").forEachIndexed { i, l ->
            val sel = (i == 1) == previous
            Box(
                Modifier.background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(18.dp))
                    .clickable { onChange(i == 1) }.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(l, style = MaterialTheme.typography.labelMedium, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * One month group. The rows can be dragged with a long press, but only inside their own month, and
 * each month keeps its own saved order, so a month he arranged under "Later" keeps that arrangement
 * when it becomes "This Month".
 */
@Composable
private fun Section(title: String, list: List<UpcomingItem>, today: LocalDate, sum: SumState, ctx: android.content.Context, resetMonths: List<YearMonth>, reorder: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val months = list.map { YearMonth.from(it.date) }.distinct().sorted()
    var orders by remember(months) { mutableStateOf(months.associateWith { Prefs.upcomingOrder(ctx, it.toString()) }) }
    var drag by remember { mutableStateOf<List<UpcomingItem>?>(null) }
    var undo by remember { mutableStateOf<List<Pair<YearMonth, List<String>>>?>(null) }
    val heights = remember { androidx.compose.runtime.mutableStateMapOf<String, Float>() }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    var headerH by remember { mutableStateOf(0.dp) }

    val display = months.flatMap { ym -> Upcoming.arrange(list.filter { YearMonth.from(it.date) == ym }, orders[ym].orEmpty()) }
    val shown = drag ?: display
    // Only the months this section resets decide whether the bar is worth showing.
    val targets = resetMonths.filter { it in months }
    val hasOrder = targets.any { orders[it].orEmpty().isNotEmpty() }

    val doReset: () -> Unit = {
        undo = targets.map { it to orders[it].orEmpty() }
        targets.forEach { Prefs.clearUpcomingOrder(ctx, it.toString()) }
        orders = orders.toMutableMap().apply { targets.forEach { m -> put(m, emptyList()) } }
        drag = null
    }
    val doUndo: () -> Unit = {
        val saved = undo
        if (saved != null) {
            saved.forEach { (m, keys) -> Prefs.setUpcomingOrder(ctx, m.toString(), keys) }
            orders = orders.toMutableMap().apply { saved.forEach { (m, keys) -> put(m, keys) } }
            undo = null
        }
    }

    // The header is wrapped only so the reset bar can be drawn over it: the bar is an overlay child,
    // so it adds no layout space and no row moves by even a pixel.
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp)
                .onSizeChanged { headerH = with(dens) { it.height.toDp() } },
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text((if (open) "\u25BE " else "\u25B8 ") + title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(amt(list.sumOf { it.amount }), fontWeight = FontWeight.Bold)
        }
        if (reorder && open && hasOrder) {
            // Thin bar at the right edge, as tall as the header row. Tapping it resets this month.
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).width(4.dp)
                    .height((headerH - 16.dp).coerceAtLeast(16.dp))
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                    .clickable { doReset() }
            )
        }
    }
    if (open) {
        if (shown.isEmpty()) Text("Nothing", style = MaterialTheme.typography.bodySmall)
        shown.forEach { i ->
            val ym = YearMonth.from(i.date)
            androidx.compose.runtime.key(i.key) {
                if (!reorder) {
                    SectionRow(i, today, sum)
                } else ReorderBox(
                    onStep = { d ->
                        val cur = drag ?: display
                        val idx = cur.indexOfFirst { it.key == i.key }
                        if (idx >= 0) {
                            // Bounds of this row's own month: a drag can never leave it.
                            val first = cur.indexOfFirst { YearMonth.from(it.date) == ym }
                            val last = cur.indexOfLast { YearMonth.from(it.date) == ym }
                            val to = idx + d
                            if (first >= 0 && to in first..last) drag = cur.toMutableList().apply { add(to, removeAt(idx)) }
                        }
                    },
                    onDrop = {
                        val o = drag
                        if (o != null) {
                            val next = orders.toMutableMap()
                            months.forEach { m ->
                                val keys = o.filter { YearMonth.from(it.date) == m }.map { it.key }
                                if (keys.isNotEmpty()) {
                                    next[m] = keys
                                    Prefs.setUpcomingOrder(ctx, m.toString(), keys)
                                }
                            }
                            orders = next
                            drag = null
                        }
                    },
                    stepPx = { d ->
                        val cur = drag ?: display
                        val idx = cur.indexOfFirst { it.key == i.key }
                        (cur.getOrNull(idx + d)?.let { heights[it.key] } ?: heights[i.key]) ?: 0f
                    }
                ) {
                    Box(Modifier.onSizeChanged { if (it.height > 0) heights[i.key] = it.height.toFloat() }) {
                        SectionRow(i, today, sum)
                    }
                }
            }
        }
        // Only after a reset, so nothing sits stranded at the bottom of a month.
        if (reorder && undo != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { doUndo() }) { Text("Undo reset", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

/** One row of a month group: label, day, amount. */
@Composable
private fun SectionRow(i: UpcomingItem, today: LocalDate, sum: SumState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(i.label, fontWeight = FontWeight.SemiBold)
            Text(dayText(i.date, today) + if (i.recurring) " \u2022 recurring" else " \u2022 credit bill", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SumAmount(amt(i.amount), i.date.toString() + "|" + i.label + "|" + i.recurring, sum, i.amount, MaterialTheme.colorScheme.onSurface)
    }
}
