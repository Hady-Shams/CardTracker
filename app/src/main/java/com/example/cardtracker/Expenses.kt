package com.example.cardtracker

import androidx.compose.foundation.Canvas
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
data class Tx(val title: String, val type: String, val date: String, val amount: Double, val category: String, val purchase: Purchase?, val expense: Expense?)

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
    expenses: List<Expense>,
    budget: Double,
    onAdd: (String) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onEditPurchase: (Card, Purchase) -> Unit,
    onOpenCredit: () -> Unit,
    trashCount: Int = 0,
    markedCount: Int = 0,
    onOpenTrash: () -> Unit = {},
    onOpenMarked: () -> Unit = {}
) {
    var ym by remember { mutableStateOf(YearMonth.now()) }
    var filter by remember { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }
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
    val searching = query.isNotBlank()
    val q = query.trim().lowercase()
    val pool = if (!searching) all else (
        purchases.filter { p -> p.description.lowercase().contains(q) || (p.category ?: "").lowercase().contains(q) || (p.delayReason ?: "").lowercase().contains(q) || money(p.amount).contains(q) || p.amount.toString().contains(q) }
            .map { p -> Tx(p.description.ifBlank { "No merchant" }, "CREDIT", p.purchaseDate, p.amount - p.refunded, p.category ?: "", p, null) } +
        expenses.filter { e -> e.merchant.lowercase().contains(q) || e.category.lowercase().contains(q) || e.note.lowercase().contains(q) || money(e.amount).contains(q) || e.amount.toString().contains(q) }
            .map { e -> Tx(e.merchant.ifBlank { "No merchant" }, e.type, e.date, e.amount, e.category, null, e) }
        ).sortedByDescending { it.date }
    val shown = pool.filter { filter == "ALL" || it.type == filter }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Expenses Tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { ym = ym.minusMonths(1) }) { Text("<") }
                Text("${ym.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${ym.year}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { ym = ym.plusMonths(1) }) { Text(">") }
            }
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
            Text("EGP ${money(total)}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
                    Text(money(t.second).substringBefore('.'), color = Color(0xFF1B1B1B), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${pct(t.second)}% of total", color = Color(0xFF1B1B1B), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        // categories
        M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("By category", fontWeight = FontWeight.Bold)
                    if (cat.isEmpty()) Text("No spending this month", style = MaterialTheme.typography.bodySmall)
                    cat.take(6).forEachIndexed { i, (n, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(CAT_COLORS[i % CAT_COLORS.size], RoundedCornerShape(5.dp)))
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
                            CAT_COLORS[i % CAT_COLORS.size], a + 1, (sw - 2).coerceAtLeast(0.5f), false,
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
                    Text("Owed ${money(summaries.sumOf { it.remaining }).substringBefore('.')}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (filter != "ALL") TextButton(onClick = { filter = "ALL" }) { Text("Show all") }
        }
        if (shown.isEmpty()) Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        // daily bars for the month (shown list)
        val daysInMonth = ym.lengthOfMonth()
        val perDay = DoubleArray(daysInMonth + 1)
        shown.forEach { t -> runCatching { LocalDate.parse(t.date).dayOfMonth }.getOrNull()?.let { perDay[it] += t.amount } }
        val maxDay = perDay.max()
        if (maxDay > 0 && !searching) {
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Daily spending", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    val barCol = MaterialTheme.colorScheme.primary
                    Canvas(Modifier.fillMaxWidth().height(56.dp).padding(top = 8.dp)) {
                        val slot = size.width / daysInMonth
                        for (d in 1..daysInMonth) {
                            val h = (perDay[d] / maxDay * size.height).toFloat()
                            if (h > 0f) drawRect(barCol, Offset((d - 1) * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$daysInMonth", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // timeline grouped by day
        val days = shown.groupBy { it.date }.toSortedMap(compareByDescending { it })
        val lineCol = MaterialTheme.colorScheme.outlineVariant
        days.entries.forEach { (date, txs) ->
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text(money(txs.sumOf { it.amount }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    txs.forEach { tx ->
                        val tcol = when (tx.type) { "CREDIT" -> C_CREDIT; "DEBIT" -> C_DEBIT; else -> C_CASH }
                        val flagged = tx.purchase?.flagged == true
                        Row(
                            Modifier.fillMaxWidth().background(if (flagged) FLAG_RED.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                                .clickable {
                                    if (tx.expense != null) onEditExpense(tx.expense)
                                    else tx.purchase?.let { p -> cards.firstOrNull { it.id == p.cardId }?.let { c -> onEditPurchase(c, p) } }
                                }.padding(vertical = 10.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (flagged) {
                                Box(Modifier.fillMaxHeight().width(5.dp).background(FLAG_RED, RoundedCornerShape(3.dp)))
                                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                            }
                            Box(Modifier.size(10.dp).background(tcol, RoundedCornerShape(5.dp)))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(tx.title, fontWeight = FontWeight.SemiBold)
                                Text(tx.type.lowercase().replaceFirstChar { it.uppercase() } + if (tx.category.isNotBlank()) " | ${tx.category}" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(money(tx.amount), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ExpenseDialog(initial: Expense?, defaultType: String, onDismiss: () -> Unit, onSave: (Expense) -> Unit, onDelete: (() -> Unit)?) {
    var amount by remember { mutableStateOf(initial?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var merchant by remember { mutableStateOf(initial?.merchant ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var type by remember { mutableStateOf(initial?.type ?: defaultType) }
    var cat by remember { mutableStateOf(initial?.category?.takeIf { it.isNotBlank() }) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New expense" else "Edit expense") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Merchant name", merchant) { merchant = it }
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(type == "CASH", { type = "CASH" }, { Text("Cash") })
                    FilterChip(type == "DEBIT", { type = "DEBIT" }, { Text("Debit") })
                }
                DateField("Date", date, false) { date = it }
                CategoryPicker(cat) { cat = it }
                Field("Notes (optional)", note) { note = it }
                if (error) Text("Please check the amount and date", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.toDoubleOrNull()
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (a == null || a <= 0 || d == null) error = true
                else onSave(Expense(id = initial?.id ?: 0, amount = a, date = d.toString(), merchant = merchant.trim(), category = cat ?: "", type = type, note = note.trim(), smsKey = initial?.smsKey))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun OwedDialog(card: Card, current: Double, default: Double, overridden: Boolean, onSave: (Double?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(if (current % 1.0 == 0.0) current.toLong().toString() else current.toString()) }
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
    var cats by remember { mutableStateOf(Prefs.categories(ctx)) }
    var rules by remember { mutableStateOf(Prefs.rules(ctx)) }
    var newCat by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Dark mode", style = MaterialTheme.typography.titleMedium)
            Text("On by default. Turn off for the light theme.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(dark, { dark = it; Prefs.setDark(ctx, it); onThemeChanged(it) })
    }
    HorizontalDivider()
    Text("Categories", style = MaterialTheme.typography.titleMedium)
    cats.forEach { c ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(c)
            if (c != "Other") TextButton(onClick = { cats = cats - c; Prefs.setCategories(ctx, cats) }) { Text("Remove") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(newCat, { newCat = it }, label = { Text("New category") }, modifier = Modifier.weight(1f), singleLine = true)
        Button(enabled = newCat.isNotBlank() && newCat.trim() !in cats, onClick = {
            cats = (cats.filter { it != "Other" } + newCat.trim() + "Other").distinct(); Prefs.setCategories(ctx, cats); newCat = ""
        }) { Text("Add") }
    }
    OutlinedButton(onClick = { cats = Prefs.defaultCategories; Prefs.setCategories(ctx, cats) }) { Text("Reset to default list") }
    HorizontalDivider()
    Text("Learned merchant rules", style = MaterialTheme.typography.titleMedium)
    Text("When you change an item's category, the app remembers merchant = category and uses it for new items.", style = MaterialTheme.typography.bodySmall)
    if (rules.isEmpty()) Text("No rules yet", style = MaterialTheme.typography.bodySmall)
    rules.entries.sortedBy { it.key }.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("$k  ->  $v", Modifier.weight(1f))
            TextButton(onClick = { rules = rules - k; Prefs.setRules(ctx, rules) }) { Text("Delete") }
        }
    }
    HorizontalDivider()
}

@Composable
fun MarkedDialog(marked: List<Purchase>, cards: List<Card>, onOpen: (Card, Purchase) -> Unit, onUnmark: (Purchase) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Marked items (${marked.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (marked.isEmpty()) Text("Nothing marked. Swipe a purchase to the right to mark it.")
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
