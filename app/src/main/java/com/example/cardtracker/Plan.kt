package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Next date a recurring item is due, today or later. */
fun nextOccurrence(r: Recurring, today: LocalDate): LocalDate {
    val base = runCatching { LocalDate.parse(r.nextDate) }.getOrDefault(today)
    var k = 0L
    while (true) {
        val d = if (r.yearly) base.plusYears(k) else base.plusMonths(k)
        if (!d.isBefore(today) || k > 2000) return d
        k++
    }
}

/** Spending per category in one month: credit purchases (minus refunds), debit and cash. */
fun monthCategorySpend(purchases: List<Purchase>, expenses: List<Expense>, ym: YearMonth): Map<String, Double> {
    val m = HashMap<String, Double>()
    purchases.filter { ymOf(it.purchaseDate) == ym }.forEach {
        val c = it.category?.takeIf { x -> x.isNotBlank() } ?: "Other"
        m[c] = (m[c] ?: 0.0) + (it.amount - it.refunded)
    }
    expenses.filter { ymOf(it.date) == ym }.forEach {
        val c = it.category.ifBlank { "Other" }
        m[c] = (m[c] ?: 0.0) + it.amount
    }
    return m
}

private val C_RED = Color(0xFFE53935)
private fun whole(v: Double) = if (UiState.hideAmounts) "\u2022\u2022\u2022" else money(v)

@Composable
private fun Tile(color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().background(color, RoundedCornerShape(26.dp)).padding(18.dp)) { content() }
}

@Composable
private fun Row2(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(14.dp)
    ) { content() }
}

@Composable
fun PlanPage(
    purchases: List<Purchase>,
    expenses: List<Expense>,
    summaries: List<CardSummary>,
    recurring: List<Recurring>,
    income: List<Income>,
    onSaveRecurring: (Recurring) -> Unit,
    onDeleteRecurring: (Recurring) -> Unit,
    onSaveIncome: (Income) -> Unit,
    onDeleteIncome: (Income) -> Unit,
    onMonthlyBudgetSaved: () -> Unit,
    onOrderReset: (String, () -> Unit) -> Unit = { _, _ -> }
) {
    val ctx = LocalContext.current
    var sub by remember { mutableStateOf(0) }
    val primary = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Plan", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            EyeButton()
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(3.dp)) {
            listOf("Budgets", "Recurring").forEachIndexed { i, l ->
                Box(
                    Modifier.weight(1f).background(if (sub == i) primary else Color.Transparent, RoundedCornerShape(21.dp))
                        .clickable { sub = i }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(l, color = if (sub == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (sub == i) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        when (sub) {
            0 -> BudgetsTab(purchases, expenses, onMonthlyBudgetSaved, onOrderReset)
            else -> RecurringTab(recurring, onSaveRecurring, onDeleteRecurring, purchases, expenses, onOrderReset)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ratioColor(r: Double): Color = when { r >= 1.0 -> C_RED; r >= 0.8 -> MaterialTheme.colorScheme.primary; else -> C_CASH }

/** Colour palette for a Plan row: the app's eight colours, a wheel for any colour, and Default to clear. */
@Composable
private fun ColorPickDialog(current: Int?, onPick: (Int) -> Unit, onDefault: () -> Unit, onDismiss: () -> Unit) {
    var wheel by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CAT_COLORS.forEach { col ->
                        val sel = current == col.toArgb()
                        Box(
                            Modifier.size(30.dp)
                                .then(if (sel) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { onPick(col.toArgb()) },
                            contentAlignment = Alignment.Center
                        ) { Box(Modifier.size(if (sel) 18.dp else 22.dp).background(col, CircleShape)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(30.dp).background(
                            Brush.sweepGradient(listOf(Color(0xFFFF5A5A), Color(0xFFF7B731), Color(0xFF4CC9A0), Color(0xFF2F7BFF), Color(0xFFB06AD8), Color(0xFFFF5A5A))),
                            CircleShape
                        ).clickable { wheel = !wheel }
                    )
                    Text("Any colour", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (wheel) ColourField(current ?: CAT_COLORS[0].toArgb()) { onPick(it) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onDefault) { Text("Default") } }
    )
}

@Composable
private fun BudgetsTab(purchases: List<Purchase>, expenses: List<Expense>, onMonthlyBudgetSaved: () -> Unit, onOrderReset: (String, () -> Unit) -> Unit = { _, _ -> }) {
    val ctx = LocalContext.current
    val ym = YearMonth.now()
    var budgets by remember { mutableStateOf(Prefs.budgets(ctx)) }
    var monthly by remember { mutableStateOf(Prefs.budget(ctx)) }
    var editCat by remember { mutableStateOf<String?>(null) }   // "" = new
    var editMonthly by remember { mutableStateOf(false) }
    val spend = monthCategorySpend(purchases, expenses, ym)
    val totalSpent = spend.values.sum()
    var catCols by remember { mutableStateOf(Prefs.catColors(ctx)) }
    var colorForCat by remember { mutableStateOf<String?>(null) }
    val catsList = Prefs.categories(ctx)
    fun catDot(name: String): Color = catCols[name]?.let { Color(it) }
        ?: CAT_COLORS[(catsList.indexOf(name).let { if (it < 0) 0 else it }) % CAT_COLORS.size]

    Row2(onClick = { editMonthly = true }) {
        Text("Monthly budget (tap to edit)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (monthly <= 0) Text("Not set", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        else {
            val r = totalSpent / monthly
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("EGP ${whole(monthly)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(pctText((r * 100).toInt()) + " used", color = ratioColor(r), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { r.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp), color = ratioColor(r), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
            Text("Spent ${whole(totalSpent)} this month", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    var bOrder by remember { mutableStateOf(Prefs.planOrder(ctx, "budget")) }
    var bDrag by remember { mutableStateOf<List<String>?>(null) }
    val bHeights = remember { mutableStateMapOf<String, Float>() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("By category", fontWeight = FontWeight.Bold)
        if (bOrder.isNotEmpty()) TextButton(onClick = {
            val saved = bOrder
            Prefs.clearPlanOrder(ctx, "budget")
            bOrder = Prefs.planOrder(ctx, "budget")
            bDrag = null
            onOrderReset("budget") { Prefs.setPlanOrder(ctx, "budget", saved); bOrder = Prefs.planOrder(ctx, "budget") }
        }) { Text("Reset order", style = MaterialTheme.typography.labelMedium) }
    }
    if (budgets.isEmpty()) Text("No category budgets yet. Add one below.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    val bSorted = budgets.entries.sortedWith(compareBy({ bOrder[it.key] ?: Float.MAX_VALUE }, { it.key }))
    val bShown = bDrag?.let { o -> o.mapNotNull { k -> bSorted.firstOrNull { it.key == k } } } ?: bSorted
    bShown.forEach { (cat, limit) ->
        val s = spend[cat] ?: 0.0
        val r = if (limit > 0) s / limit else 0.0
        key(cat) {
        ReorderBox(
            onStep = { d ->
                val cur = bDrag ?: bShown.map { it.key }
                val i = cur.indexOf(cat)
                val j = i + d
                if (i >= 0 && j in cur.indices) bDrag = cur.toMutableList().apply { add(j, removeAt(i)) }
            },
            onDrop = {
                val o = bDrag
                if (o != null) {
                    Prefs.setPlanOrder(ctx, "budget", o.mapIndexed { i, k -> k to i.toFloat() }.toMap())
                    bOrder = Prefs.planOrder(ctx, "budget")
                    bDrag = null
                }
            },
            stepPx = { d ->
                val cur = bDrag ?: bShown.map { it.key }
                val i = cur.indexOf(cat)
                val nb = cur.getOrNull(i + d)
                (nb?.let { bHeights[it] } ?: bHeights[cat]) ?: 0f
            }
        ) {
        Box(Modifier.onSizeChanged { if (it.height > 0) bHeights[cat] = it.height.toFloat() }) {
        Row2(onClick = { editCat = cat }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).clickable { colorForCat = cat }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(14.dp).background(catDot(cat), RoundedCornerShape(7.dp)))
                    }
                    Text(cat, fontWeight = FontWeight.SemiBold)
                }
                Text("${whole(s)} / ${whole(limit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { r.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp), color = ratioColor(r), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
            if (r >= 1.0) Text("Over by ${whole(s - limit)}", style = MaterialTheme.typography.labelSmall, color = C_RED, fontWeight = FontWeight.Bold)
        }
        }
        }
        }
    }
    colorForCat?.let { cat ->
        ColorPickDialog(
            current = Prefs.catColors(ctx)[cat],
            onPick = { c -> val m = Prefs.catColors(ctx) + (cat to c); Prefs.setCatColors(ctx, m); catCols = m; colorForCat = null },
            onDefault = { val m = Prefs.catColors(ctx) - cat; Prefs.setCatColors(ctx, m); catCols = m; colorForCat = null },
            onDismiss = { colorForCat = null }
        )
    }
    OutlinedButton(onClick = { editCat = "" }, modifier = Modifier.fillMaxWidth()) { Text("+ Add category budget") }
    Text("Green below 80%, orange from 80%, red from 100%.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (editMonthly) {
        var txt by remember { mutableStateOf(if (monthly > 0) fmt2(monthly) else "") }
        AlertDialog(
            onDismissRequest = { editMonthly = false },
            title = { Text("Monthly budget") },
            text = { Field("Amount (0 = none)", txt, KeyboardType.Decimal) { txt = it } },
            confirmButton = { TextButton(onClick = {
                val v = txt.toDoubleOrNull() ?: 0.0
                Prefs.setBudget(ctx, v); monthly = v; onMonthlyBudgetSaved(); editMonthly = false
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editMonthly = false }) { Text("Cancel") } }
        )
    }
    editCat?.let { current ->
        var cat by remember { mutableStateOf(current.ifBlank { null }) }
        var txt by remember { mutableStateOf(budgets[current]?.let { fmt2(it) } ?: "") }
        var err by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editCat = null },
            title = { Text(if (current.isBlank()) "New category budget" else "Edit budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Prefs.categories(ctx).forEach { c -> FilterChip(cat == c, { cat = c }, { Text(c) }) }
                    }
                    Field("Monthly limit", txt, KeyboardType.Decimal) { txt = it }
                    if (err) Text("Pick a category and a limit above 0", color = MaterialTheme.colorScheme.error)
                    if (current.isNotBlank()) TextButton(onClick = {
                        budgets = budgets - current; Prefs.setBudgets(ctx, budgets); editCat = null
                    }) { Text("Delete budget", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = {
                val v = txt.toDoubleOrNull()
                val c = cat
                if (c == null || v == null || v <= 0) err = true
                else { budgets = (budgets - current) + (c to v); Prefs.setBudgets(ctx, budgets); editCat = null }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editCat = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun RecurringTab(recurring: List<Recurring>, onSave: (Recurring) -> Unit, onDelete: (Recurring) -> Unit, purchases: List<Purchase> = emptyList(), expenses: List<Expense> = emptyList(), onOrderReset: (String, () -> Unit) -> Unit = { _, _ -> }) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var remind by remember { mutableStateOf(Prefs.recurRemind(ctx)) }
    var edit by remember { mutableStateOf<Recurring?>(null) }
    var adding by remember { mutableStateOf(false) }
    val perMonth = recurring.sumOf { if (it.yearly) it.amount / 12.0 else it.amount }
    var recColors by remember { mutableStateOf(Prefs.recColors(ctx)) }
    var colorFor by remember { mutableStateOf<Recurring?>(null) }
    Tile(C_CREDIT) {
        Text("Recurring per month", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("EGP ${whole(perMonth)}", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("${recurring.size} items", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
        }
    }
    SuggestedRecurring(purchases, expenses, recurring, onSave)
    if (recurring.isEmpty()) Text("Nothing here yet. Add subscriptions, bills or installments.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    var rOrder by remember { mutableStateOf(Prefs.planOrder(ctx, "recurring")) }
    var rDrag by remember { mutableStateOf<List<String>?>(null) }
    val rHeights = remember { mutableStateMapOf<String, Float>() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Recurring items", fontWeight = FontWeight.Bold)
        if (rOrder.isNotEmpty()) TextButton(onClick = {
            val saved = rOrder
            Prefs.clearPlanOrder(ctx, "recurring")
            rOrder = Prefs.planOrder(ctx, "recurring")
            rDrag = null
            onOrderReset("recurring") { Prefs.setPlanOrder(ctx, "recurring", saved); rOrder = Prefs.planOrder(ctx, "recurring") }
        }) { Text("Reset order", style = MaterialTheme.typography.labelMedium) }
    }
    val rSorted = recurring.sortedWith(compareBy({ rOrder[it.id.toString()] ?: Float.MAX_VALUE }, { nextOccurrence(it, today) }, { it.name }))
    val rShown = rDrag?.let { o -> o.mapNotNull { k -> rSorted.firstOrNull { it.id.toString() == k } } } ?: rSorted
    rShown.forEach { r ->
        val next = nextOccurrence(r, today)
        val days = ChronoUnit.DAYS.between(today, next)
        val dot = recColors[r.id.toString()]?.let { Color(it) } ?: CAT_COLORS[((r.id % CAT_COLORS.size) + CAT_COLORS.size) % CAT_COLORS.size]
        key(r.id) {
        ReorderBox(
            onStep = { d ->
                val cur = rDrag ?: rShown.map { it.id.toString() }
                val k0 = r.id.toString()
                val i = cur.indexOf(k0)
                val j = i + d
                if (i >= 0 && j in cur.indices) rDrag = cur.toMutableList().apply { add(j, removeAt(i)) }
            },
            onDrop = {
                val o = rDrag
                if (o != null) {
                    Prefs.setPlanOrder(ctx, "recurring", o.mapIndexed { i, k -> k to i.toFloat() }.toMap())
                    rOrder = Prefs.planOrder(ctx, "recurring")
                    rDrag = null
                }
            },
            stepPx = { d ->
                val cur = rDrag ?: rShown.map { it.id.toString() }
                val k0 = r.id.toString()
                val i = cur.indexOf(k0)
                val nb = cur.getOrNull(i + d)
                (nb?.let { rHeights[it] } ?: rHeights[k0]) ?: 0f
            }
        ) {
        Box(Modifier.onSizeChanged { if (it.height > 0) rHeights[r.id.toString()] = it.height.toFloat() }) {
        Row2(onClick = { edit = r }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clickable { colorFor = r }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(14.dp).background(dot, RoundedCornerShape(7.dp)))
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(r.name, fontWeight = FontWeight.SemiBold)
                    Text((if (r.yearly) "Yearly" else "Monthly") + " | $next", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(whole(r.amount), fontWeight = FontWeight.Bold)
                    Text(if (days == 0L) "today" else if (days == 1L) "tomorrow" else "in $days days", style = MaterialTheme.typography.labelSmall,
                        color = if (days <= 7) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        }
        }
        }
    }
    colorFor?.let { r ->
        ColorPickDialog(
            current = Prefs.recColors(ctx)[r.id.toString()],
            onPick = { c -> val m = Prefs.recColors(ctx) + (r.id.toString() to c); Prefs.setRecColors(ctx, m); recColors = m; colorFor = null },
            onDefault = { val m = Prefs.recColors(ctx) - r.id.toString(); Prefs.setRecColors(ctx, m); recColors = m; colorFor = null },
            onDismiss = { colorFor = null }
        )
    }
    Row2 {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Remind me before", fontWeight = FontWeight.SemiBold)
                Text("Notification the day before, at ${Prefs.reminderTimeText(ctx)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = remind, onCheckedChange = { remind = it; Prefs.setRecurRemind(ctx, it); Reminders.schedule(ctx) })
        }
    }
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ Add recurring expense") }

    if (adding || edit != null) {
        val init = edit
        var name by remember { mutableStateOf(init?.name ?: "") }
        var amount by remember { mutableStateOf(init?.amount?.let { fmt2(it) } ?: "") }
        var yearly by remember { mutableStateOf(init?.yearly ?: false) }
        var date by remember { mutableStateOf(init?.nextDate ?: today.toString()) }
        var err by remember { mutableStateOf(false) }
        val close = { adding = false; edit = null }
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(if (init == null) "New recurring expense" else "Edit recurring expense") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field("Name", name) { name = it }
                    Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(!yearly, { yearly = false }, { Text("Monthly") })
                        FilterChip(yearly, { yearly = true }, { Text("Yearly") })
                    }
                    DateField("Next due date", date, false) { date = it }
                    if (err) Text("Please check the name, amount and date", color = MaterialTheme.colorScheme.error)
                    if (init != null) TextButton(onClick = { onDelete(init); close() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = {
                val a = amount.toDoubleOrNull()
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (name.isBlank() || a == null || a <= 0 || d == null) err = true
                else { onSave(Recurring(id = init?.id ?: 0, name = name.trim(), amount = a, yearly = yearly, nextDate = d.toString())); close() }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { close() }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SpentGroup(title: String, total: Double, indent: Int, big: Boolean, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = indent.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .clickable { open = !open }.padding(horizontal = 12.dp, vertical = if (big) 10.dp else 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text((if (open) "\u25BE " else "\u25B8 ") + title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Text(amtShort(total), fontWeight = FontWeight.Bold)
    }
    if (open) content()
}

@Composable
private fun SpentDays(lines: List<SpentLine>, fmt: java.time.format.DateTimeFormatter, keyPrefix: String, indent: Int, creditStyle: Boolean) {
    if (lines.isEmpty()) Text("None.", Modifier.padding(start = indent.dp), style = MaterialTheme.typography.bodySmall)
    lines.groupBy { it.date }.toSortedMap(compareByDescending { it }).forEach { (d, ls) ->
        SpentGroup(d.format(fmt), ls.sumOf { it.amount }, indent, false) {
            ls.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(start = (indent + 12).dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(l.title)
                        Text(if (creditStyle) "Pay date ${l.date} \u2022 ${l.sub}" else "${l.date} \u2022 ${l.sub}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(amt(l.amount))
                }
            }
        }
    }
}

@Composable
fun SafeDetailContent(
    purchases: List<Purchase>, expenses: List<Expense>, summaries: List<CardSummary>,
    income: List<Income>, recurring: List<Recurring>, onSave: (Income) -> Unit, onDelete: (Income) -> Unit,
    allPurchases: List<Purchase> = purchases
) {
    val today = LocalDate.now()
    val ym = YearMonth.from(today)
    val inc = income.filter { ymOf(it.date) == ym }
    val totalIncome = inc.sumOf { it.amount }
    val sr = SafeToSpend.compute(summaries.map { it.card }, allPurchases, expenses, recurring, income, today)
    val spent = sr.debitCash + sr.creditDue
    val left = sr.safe
    val daysLeft = (ym.lengthOfMonth() - today.dayOfMonth).coerceAtLeast(1)
    var edit by remember { mutableStateOf<Income?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showSpent by remember { mutableStateOf(false) }
    if (showSpent) {
        val (dcLines, crLines) = SpentBreakdown.lines(summaries.map { it.card }, allPurchases, expenses, today)
        AlertDialog(
            onDismissRequest = { showSpent = false },
            title = { Text("Spent this month") },
            text = {
                val dayFmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Total spent: ${whole(spent)}", fontWeight = FontWeight.Bold)
                    SpentGroup("Cash", dcLines.filter { it.sub != "Debit" }.sumOf { it.amount }, 0, true) {
                        SpentDays(dcLines.filter { it.sub != "Debit" }, dayFmt, "cash", 14, false)
                    }
                    SpentGroup("Debit", dcLines.filter { it.sub == "Debit" }.sumOf { it.amount }, 0, true) {
                        SpentDays(dcLines.filter { it.sub == "Debit" }, dayFmt, "debit", 14, false)
                    }
                    SpentGroup("Credit", crLines.sumOf { it.amount }, 0, true) {
                        val unp = crLines.filter { !it.paid }; val pd = crLines.filter { it.paid }
                        SpentGroup("Unpaid", unp.sumOf { it.amount }, 14, false) { SpentDays(unp, dayFmt, "cunpaid", 28, true) }
                        SpentGroup("Paid", pd.sumOf { it.amount }, 14, false) { SpentDays(pd, dayFmt, "cpaid", 28, true) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpent = false }) { Text("Close") } }
        )
    }

    Tile(C_CASH) {
        val ink = Color(0xFF0F3D30)
        Text("Safe to spend this month", color = ink, style = MaterialTheme.typography.bodyMedium)
        Text("EGP ${whole(left)}", color = if (left < 0) C_RED else ink, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("${ym.lengthOfMonth() - today.dayOfMonth} days left" + if (left > 0) " | about ${whole(left / daysLeft)} per day" else "", color = ink, style = MaterialTheme.typography.bodySmall)
        Text("Income ${whole(totalIncome)} - Spent ${whole(spent)} - Recurring ${whole(sr.recurring)}", color = ink, style = MaterialTheme.typography.bodySmall)
    }
    Row2 {
        Text("Income vs spending", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        val top = maxOf(totalIncome, spent, 1.0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Income", Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { (totalIncome / top).toFloat() }, modifier = Modifier.weight(1f).height(12.dp), color = C_CASH, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        }
        Text(whole(totalIncome), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Row(Modifier.clickable { showSpent = true }, verticalAlignment = Alignment.CenterVertically) {
            Text("Spent", Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { (spent / top).toFloat() }, modifier = Modifier.weight(1f).height(12.dp), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        }
        Text(whole(spent), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Text("Spent = debit + cash ${whole(sr.debitCash)} + credit bills due this month ${whole(sr.creditDue)}  (tap to see items)", Modifier.clickable { showSpent = true }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        if (sr.dueLater > 0) Text("Credit due later: ${whole(sr.dueLater)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Income this month", fontWeight = FontWeight.Bold)
    if (inc.isEmpty()) Text("No income added for this month.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    inc.forEach { i ->
        Row2(onClick = { edit = i }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).background(C_CASH, RoundedCornerShape(7.dp)))
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(i.label.ifBlank { "Income" }, fontWeight = FontWeight.SemiBold)
                    Text(i.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("+" + whole(i.amount), color = C_CASH, fontWeight = FontWeight.Bold)
            }
        }
    }
    OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ Add income") }
    Text("Left = income minus everything spent this month (credit, debit, cash).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (adding || edit != null) {
        val init = edit
        var label by remember { mutableStateOf(init?.label ?: "") }
        var amount by remember { mutableStateOf(init?.amount?.let { fmt2(it) } ?: "") }
        var date by remember { mutableStateOf(init?.date ?: today.toString()) }
        var err by remember { mutableStateOf(false) }
        val close = { adding = false; edit = null }
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(if (init == null) "Add income" else "Edit income") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field("Label (Salary, Freelance...)", label) { label = it }
                    Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                    DateField("Date", date, false) { date = it }
                    if (err) Text("Please check the amount and date", color = MaterialTheme.colorScheme.error)
                    if (init != null) TextButton(onClick = { onDelete(init); close() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = {
                val a = amount.toDoubleOrNull()
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (a == null || a <= 0 || d == null) err = true
                else { onSave(Income(id = init?.id ?: 0, label = label.trim(), amount = a, date = d.toString())); close() }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { close() }) { Text("Cancel") } }
        )
    }
}

/** Last month at a glance: spent, income, saved, top category. */
@Composable
private fun MonthlySummary(purchases: List<Purchase>, expenses: List<Expense>, income: List<Income>) {
    val last = YearMonth.now().minusMonths(1)
    val spent = Analytics.monthlyTotals(purchases, expenses, 1, last).firstOrNull()?.second ?: 0.0
    val inc = income.filter { ymOf(it.date) == last }.sumOf { it.amount }
    val topCat = monthCategorySpend(purchases, expenses, last).maxByOrNull { it.value }
    Tile(MaterialTheme.colorScheme.primaryContainer) {
        Text("Last month summary", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Spent", color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("EGP ${whole(spent)}", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Income", color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("EGP ${whole(inc)}", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (inc - spent >= 0) "Saved" else "Overspent", color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("EGP ${whole(kotlin.math.abs(inc - spent))}", color = if (inc - spent >= 0) C_CASH else C_RED, fontWeight = FontWeight.Bold)
        }
        if (topCat != null) Text("Top category: ${topCat.key} (${whole(topCat.value)})", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall)
    }
}

/** Simple bar chart: total spending per month, last 6 months. */
@Composable
private fun MonthlyChart(purchases: List<Purchase>, expenses: List<Expense>) {
    val totals = Analytics.monthlyTotals(purchases, expenses, 6, YearMonth.now())
    val maxV = (totals.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
    Row2 {
        Text("Spending by month", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            totals.forEach { (_, v) ->
                Box(
                    Modifier.weight(1f).height((110 * (v / maxV)).dp.coerceAtLeast(3.dp))
                        .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            totals.forEach { (ym, v) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(whole(v).substringBefore('.'), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Auto-detected likely recurring items (same merchant + similar amount in 3+ months). */
@Composable
private fun SuggestedRecurring(purchases: List<Purchase>, expenses: List<Expense>, recurring: List<Recurring>, onSave: (Recurring) -> Unit) {
    val ctx = LocalContext.current
    var dismissed by remember { mutableStateOf(Prefs.dismissedRecurring(ctx)) }
    val existing = recurring.map { it.name.trim().lowercase() }.toSet()
    val items = purchases.filter { !it.isTransfer }.map { Triple(it.description, it.amount - it.refunded, it.purchaseDate) } +
        expenses.map { Triple(it.merchant, it.amount, it.date) }
    val suggestions = Analytics.detectRecurring(items, existing + dismissed)
    if (suggestions.isEmpty()) return
    Text("Suggested recurring", fontWeight = FontWeight.Bold)
    suggestions.forEach { sg ->
        Row2 {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(sg.name, fontWeight = FontWeight.SemiBold)
                    Text("About ${whole(sg.amount)} - seen in ${sg.months} months", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = {
                    onSave(Recurring(id = 0, name = sg.name, amount = sg.amount, yearly = false, nextDate = Analytics.nextMonthDate(sg.lastDate)))
                }) { Text("Add") }
                TextButton(onClick = {
                    dismissed = dismissed + sg.key; Prefs.setDismissedRecurring(ctx, dismissed)
                }) { Text("Dismiss") }
            }
        }
    }
}
