package com.example.cardtracker

import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.YearMonth

/** Color of a category: the one picked in the app, else a default by position. */
fun catColor(ctx: android.content.Context, name: String, cats: List<String>): Color {
    val saved = Prefs.catColors(ctx)[name]
    if (saved != null) return Color(saved)
    val i = cats.indexOf(name).let { if (it < 0) 0 else it }
    return CAT_COLORS[i % CAT_COLORS.size]
}

private fun catOfP(p: Purchase) = p.category?.takeIf { it.isNotBlank() } ?: "Other"
private fun catOfE(e: Expense) = e.category.ifBlank { "Other" }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(
    ym: YearMonth, purchases: List<Purchase>, expenses: List<Expense>,
    onSetCategory: (Purchase?, Expense?, String, Boolean) -> Unit,
    onAssignMerchant: (String, String) -> Unit,
    onRename: (String, String) -> Unit, onRemove: (String) -> Unit,
    onSwitchMode: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var rev by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }
    var sortMode by remember { mutableStateOf(false) }
    var newCat by remember { mutableStateOf("") }
    var renameText by remember { mutableStateOf("") }
    @Suppress("UNUSED_EXPRESSION") rev
    val cats = Prefs.categories(ctx).let { if ("Other" in it) it else it + "Other" }
    val mp = purchases.filter { ymOf(it.purchaseDate) == ym }
    val me = expenses.filter { ymOf(it.date) == ym }
    val ymLast = ym.minusMonths(1)
    val mpLast = purchases.filter { ymOf(it.purchaseDate) == ymLast }
    val meLast = expenses.filter { ymOf(it.date) == ymLast }
    var caps by remember { mutableStateOf(Prefs.budgets(ctx)) }
    var capEdit by remember { mutableStateOf<String?>(null) }
    var capBanner by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sortMode) "Sort 'Other' by merchant" else open ?: "Categories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    onSwitchMode?.let { switch -> DonutModeToggle(false) { on -> if (on) switch() } }
                    TextButton(onClick = { if (sortMode) sortMode = false else if (open != null) open = null else onDismiss() }) { Text(if (sortMode || open != null) "Back" else "Close") }
                }
                if (sortMode) {
                    Text("Items with no category (all months). One tap puts every item of that merchant in a category, and the app remembers it.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    data class G(val name: String, val count: Int, val total: Double)
                    val groups = (purchases.filter { catOfP(it) == "Other" }.map { it.description.ifBlank { "No merchant" } to (it.amount - it.refunded) } +
                        expenses.filter { catOfE(it) == "Other" }.map { it.merchant.ifBlank { "No merchant" } to it.amount })
                        .groupBy { Prefs.ruleKey(it.first) }
                        .map { (_, v) -> G(v.first().first, v.size, v.sumOf { it.second }) }.sortedByDescending { it.total }
                    if (groups.isEmpty()) Text("Everything has a category.")
                    groups.forEach { g ->
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(g.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${g.count} items  ${amtShort(g.total)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                cats.filter { it != "Other" }.forEach { c ->
                                    FilterChip(false, { onAssignMerchant(g.name, c); rev++ }, { Text(c) })
                                }
                            }
                        }
                    }
                } else if (open == null) {
                    Text("Tap a category to see its items. Tap a color dot to change the color.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    capBanner?.let { Text(it, color = Color(0xFFFFB020), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall) }
                    val totals = cats.map { c -> c to (mp.filter { catOfP(it) == c }.sumOf { it.amount - it.refunded } + me.filter { catOfE(it) == c }.sumOf { it.amount }) }
                    val counts = cats.associateWith { c -> mp.count { catOfP(it) == c } + me.count { catOfE(it) == c } }
                    totals.forEach { (c, v) ->
                        var picking by remember(c) { mutableStateOf(false) }
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp)).padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                ColourDot(catColor(ctx, c, cats).toArgb(), 24) { picking = true }
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp).clickable { open = c; renameText = c }) {
                                    Text(c, fontWeight = FontWeight.SemiBold)
                                    Text("${counts[c]} items this month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(amtShort(v), fontWeight = FontWeight.Bold, modifier = Modifier.clickable { open = c; renameText = c })
                                Text("  >", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { open = c; renameText = c })
                            }
                            run {
                                val lastV = mpLast.filter { catOfP(it) == c }.sumOf { it.amount - it.refunded } + meLast.filter { catOfE(it) == c }.sumOf { it.amount }
                                val cap = caps[c] ?: 0.0
                                val frac = when { cap > 0 -> v / cap; lastV > 0 -> v / lastV; else -> 0.0 }
                                val barColor = when { cap > 0 && frac >= 1.0 -> Color(0xFFE53935); cap > 0 && frac >= 0.8 -> Color(0xFFFFB020); else -> MaterialTheme.colorScheme.secondary }
                                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    LinearProgressIndicator(progress = { frac.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = barColor, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Last month: ${amtShort(lastV)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        TextButton(onClick = { capEdit = c }) {
                                            Text(if (cap > 0) "Cap: ${amtShort(cap)}/mo" else "Set monthly cap", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    if (cap > 0 && v >= cap) Text("Over the monthly cap by ${amtShort(v - cap)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                                    else if (cap > 0 && v >= cap * 0.8) Text("Close to the monthly cap", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFB020), fontWeight = FontWeight.Bold)
                                }
                            }
                            if (picking) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (picking) PaletteDialog(catColor(ctx, c, cats).toArgb(), onDismiss = { picking = false }) { col ->
                                    Prefs.setCatColors(ctx, Prefs.catColors(ctx) + (c to col)); picking = false; rev++
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newCat, { newCat = it }, label = { Text("New category") }, modifier = Modifier.weight(1f), singleLine = true)
                        Button(enabled = newCat.isNotBlank() && newCat.trim() !in cats, onClick = {
                            Prefs.setCategories(ctx, (cats.filter { it != "Other" } + newCat.trim() + "Other").distinct()); newCat = ""; rev++
                        }) { Text("Add") }
                    }
                    capEdit?.let { c ->
                        var txt by remember(c) { mutableStateOf(caps[c]?.let { money(it).substringBefore('.').replace(",", "") } ?: "") }
                        AlertDialog(
                            onDismissRequest = { capEdit = null },
                            title = { Text("Monthly cap - $c") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(txt, { txt = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("Cap per month (0 = none)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Text("This month so far: ${amt(totals.firstOrNull { it.first == c }?.second ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    val v = txt.toDoubleOrNull() ?: 0.0
                                    caps = if (v > 0) caps + (c to v) else caps - c
                                    Prefs.setBudgets(ctx, caps)
                                    val spentNow = totals.firstOrNull { it.first == c }?.second ?: 0.0
                                    if (v > 0 && spentNow > v) capBanner = "$c is over its cap: ${amt(spentNow)} of ${amt(v)} this month"
                                    capEdit = null; rev++
                                }) { Text("Save") }
                            },
                            dismissButton = { TextButton(onClick = { capEdit = null }) { Text("Cancel") } }
                        )
                    }
                    val otherCount = counts["Other"] ?: 0
                    val allOther = purchases.count { catOfP(it) == "Other" } + expenses.count { catOfE(it) == "Other" }
                    if (allOther > 0) Button(onClick = { sortMode = true }, Modifier.fillMaxWidth()) { Text("Sort 'Other' by merchant ($allOther items)") }
                    @Suppress("UNUSED_EXPRESSION") otherCount
                } else {
                    val c = open!!
                    if (c != "Other") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(renameText, { renameText = it }, label = { Text("Rename") }, modifier = Modifier.weight(1f), singleLine = true)
                            TextButton(enabled = renameText.isNotBlank() && renameText.trim() != c, onClick = { onRename(c, renameText.trim()); open = renameText.trim(); rev++ }) { Text("Save") }
                        }
                        OutlinedButton(onClick = { onRemove(c); open = null; rev++ }) { Text("Remove category (items go to Other)", color = MaterialTheme.colorScheme.error) }
                    }
                    data class Row2(val p: Purchase?, val e: Expense?, val title: String, val date: String, val amount: Double)
                    val rows = (mp.filter { catOfP(it) == c }.map { Row2(it, null, it.description.ifBlank { "No merchant" }, it.purchaseDate, it.amount - it.refunded) } +
                        me.filter { catOfE(it) == c }.map { Row2(null, it, it.merchant.ifBlank { "No merchant" }, it.date, it.amount) }).sortedByDescending { it.date }
                    if (rows.isEmpty()) Text("No items this month.")
                    rows.forEach { r ->
                        var edit by remember(r.p?.id, r.e?.id, c) { mutableStateOf(false) }
                        var onlyThis by remember { mutableStateOf(false) }
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).clickable { edit = !edit }.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(r.date + if (r.p != null) " | Credit" else " | " + r.e!!.type.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(amt(r.amount), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                            }
                            if (edit) {
                                Text("Move to:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    cats.filter { it != c }.forEach { nc ->
                                        FilterChip(false, { onSetCategory(r.p, r.e, nc, !onlyThis); edit = false; rev++ }, { Text(nc) })
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(onlyThis, { onlyThis = it })
                                    Text("Only this item (do not change the merchant rule)", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The month cut by merchant, shaped like the categories page: one card per merchant, tap for its items. */
@Composable
fun MerchantsScreen(
    ym: YearMonth, purchases: List<Purchase>, expenses: List<Expense>,
    onSwitchMode: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    val targets = mergeTargetsOf(ctx)
    val mp = purchases.filter { ymOf(it.purchaseDate) == ym }
    val me = expenses.filter { ymOf(it.date) == ym }
    val ymLast = ym.minusMonths(1)
    val mpLast = purchases.filter { ymOf(it.purchaseDate) == ymLast }
    val meLast = expenses.filter { ymOf(it.date) == ymLast }

    fun totalsOf(ps: List<Purchase>, es: List<Expense>): Map<String, Double> =
        (ps.map { merchantGroupOf(it.description, targets) to (it.amount - it.refunded) } +
            es.map { merchantGroupOf(it.merchant, targets) to it.amount })
            .groupBy { it.first }.map { (k, v) -> k to v.sumOf { it.second } }.toMap()
    fun countsOf(ps: List<Purchase>, es: List<Expense>): Map<String, Int> =
        (ps.map { merchantGroupOf(it.description, targets) } + es.map { merchantGroupOf(it.merchant, targets) })
            .groupingBy { it }.eachCount()

    val now = totalsOf(mp, me)
    val last = totalsOf(mpLast, meLast)
    val counts = countsOf(mp, me)
    val list = now.entries.sortedByDescending { it.value }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(open ?: "Merchants", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    onSwitchMode?.let { switch -> DonutModeToggle(true) { on -> if (!on) switch() } }
                    TextButton(onClick = { if (open != null) open = null else onDismiss() }) { Text(if (open != null) "Back" else "Close") }
                }
                if (open == null) {
                    Text("Tap a merchant to see its items this month.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (list.isEmpty()) Text("No spending this month.")
                    list.forEach { (m, v) ->
                        val lastV = last[m] ?: 0.0
                        val frac = if (lastV > 0) v / lastV else 0.0
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp)).padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(14.dp).background(merchantColor(m), RoundedCornerShape(7.dp)))
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp).clickable { open = m }) {
                                    Text(m, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${counts[m] ?: 0} items this month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(amtShort(v), fontWeight = FontWeight.Bold, modifier = Modifier.clickable { open = m })
                                Text("  >", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { open = m })
                            }
                            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                LinearProgressIndicator(
                                    progress = { frac.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                                Text("Last month: ${amtShort(lastV)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    val m = open!!
                    data class MRow(val title: String, val date: String, val kind: String, val amount: Double)
                    val rows = (mp.filter { merchantGroupOf(it.description, targets) == m }
                        .map { MRow(it.description.ifBlank { "No merchant" }, it.purchaseDate, "Credit", it.amount - it.refunded) } +
                        me.filter { merchantGroupOf(it.merchant, targets) == m }
                            .map { MRow(it.merchant.ifBlank { "No merchant" }, it.date, it.type.lowercase().replaceFirstChar { c -> c.uppercase() }, it.amount) })
                        .sortedByDescending { it.date }
                    if (rows.isEmpty()) Text("No items this month.")
                    rows.forEach { r ->
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(r.date + " | " + r.kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(amt(r.amount), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
