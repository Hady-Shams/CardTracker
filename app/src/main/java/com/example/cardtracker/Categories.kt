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
import androidx.compose.material3.FilterChip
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
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sortMode) "Sort 'Other' by merchant" else open ?: "Categories", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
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
                                Text("${g.count} items  ${money(g.total).substringBefore('.')}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    val totals = cats.map { c -> c to (mp.filter { catOfP(it) == c }.sumOf { it.amount - it.refunded } + me.filter { catOfE(it) == c }.sumOf { it.amount }) }
                    val counts = cats.associateWith { c -> mp.count { catOfP(it) == c } + me.count { catOfE(it) == c } }
                    totals.forEach { (c, v) ->
                        var picking by remember(c) { mutableStateOf(false) }
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp)).padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(24.dp).background(catColor(ctx, c, cats), RoundedCornerShape(12.dp)).clickable { picking = !picking })
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp).clickable { open = c; renameText = c }) {
                                    Text(c, fontWeight = FontWeight.SemiBold)
                                    Text("${counts[c]} items this month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(money(v).substringBefore('.'), fontWeight = FontWeight.Bold, modifier = Modifier.clickable { open = c; renameText = c })
                                Text("  >", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { open = c; renameText = c })
                            }
                            if (picking) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                var wheel by remember(c) { mutableStateOf(false) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CAT_COLORS.forEach { col ->
                                        Box(Modifier.size(28.dp).background(col, RoundedCornerShape(14.dp)).clickable {
                                            Prefs.setCatColors(ctx, Prefs.catColors(ctx) + (c to col.toArgb()))
                                            picking = false; rev++
                                        })
                                    }
                                    Box(
                                        Modifier.size(28.dp).background(
                                            androidx.compose.ui.graphics.Brush.sweepGradient(
                                                listOf(Color(0xFFFF5A5A), Color(0xFFF7B731), Color(0xFF4CC9A0), Color(0xFF2F7BFF), Color(0xFFB06AD8), Color(0xFFFF5A5A))
                                            ), RoundedCornerShape(14.dp)
                                        ).clickable { wheel = !wheel }
                                    )
                                }
                                if (wheel) ColorPicker(catColor(ctx, c, cats).toArgb()) { col ->
                                    Prefs.setCatColors(ctx, Prefs.catColors(ctx) + (c to col)); rev++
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
                                Text(money(r.amount), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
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
