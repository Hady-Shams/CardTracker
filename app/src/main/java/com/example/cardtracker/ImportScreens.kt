package com.example.cardtracker

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm")
private fun fmtDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dateFmt)

@Composable
fun CardPicker(cards: List<Card>, selectedId: Int?, noneLabel: String, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chosen = cards.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(chosen?.label ?: noneLabel) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(noneLabel) }, onClick = { onSelect(null); open = false })
            cards.forEach { c ->
                DropdownMenuItem(text = { Text(c.label) }, onClick = { onSelect(c.id); open = false })
            }
        }
    }
}

@Composable
fun DebitPicker(cards: List<DebitCard>, selectedId: Int?, noneLabel: String, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chosen = cards.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(chosen?.let { it.name + (it.last4?.let { l -> " $l" } ?: "") } ?: noneLabel) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(noneLabel) }, onClick = { onSelect(null); open = false })
            cards.forEach { c ->
                DropdownMenuItem(text = { Text(c.name + (c.last4?.let { " $it" } ?: "")) }, onClick = { onSelect(c.id); open = false })
            }
        }
    }
}

/** Full-screen screen: tick individual messages of one sender and import them onto a card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PickMessagesDialog(
    sender: String,
    messages: List<SmsMsg>,
    cards: List<Card>,
    debitCards: List<DebitCard> = emptyList(),
    onBack: () -> Unit,
    onImport: (Card, List<SmsMsg>) -> Unit,
    onImportDebit: ((DebitCard, List<SmsMsg>) -> Unit)? = null
) {
    val selected = remember { mutableStateMapOf<Long, Boolean>() }
    // The card already set for this sender, credit or debit, comes in selected: no second question.
    val mapped = SmsImporter.matchCards(cards, sender).map { "C:" + it.id } + SmsImporter.matchDebit(debitCards, sender).map { "D:" + it.id }
    var ref by remember { mutableStateOf(mapped.firstOrNull() ?: "") }
    var query by remember { mutableStateOf("") }
    val shown = messages.filter { query.isBlank() || it.body.contains(query, ignoreCase = true) }
    val picked = messages.filter { selected[it.id] == true }
    val card = cards.firstOrNull { "C:" + it.id == ref }
    val dCard = debitCards.firstOrNull { "D:" + it.id == ref }

    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Messages from $sender", style = MaterialTheme.typography.titleLarge)
                Text("Tick the messages to import (last 90 days).", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                    Text("Add to card:", Modifier.padding(top = 12.dp, end = 4.dp))
                    AnyCardPicker(cards, debitCards, ref) { ref = it }
                    TextButton(onClick = { shown.forEach { selected[it.id] = true } }) { Text("Select all") }
                    TextButton(onClick = { selected.clear() }) { Text("Clear") }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    label = { Text("Search in these messages") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (shown.isEmpty()) item { Text(if (messages.isEmpty()) "No messages from this sender in the last 90 days." else "Nothing matches this search.") }
                    items(shown, key = { it.id }) { m ->
                        Row(
                            Modifier.fillMaxWidth().clickable { selected[m.id] = selected[m.id] != true },
                            verticalAlignment = Alignment.Top
                        ) {
                            Checkbox(checked = selected[m.id] == true, onCheckedChange = { selected[m.id] = it })
                            Column(Modifier.padding(top = 12.dp)) {
                                Text(
                                    fmtDate(m.date),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(m.body, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider()
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onBack) { Text("Back") }
                    Button(
                        onClick = {
                            if (ref.startsWith("D:")) dCard?.let { onImportDebit?.invoke(it, picked) }
                            else card?.let { onImport(it, picked) }
                        },
                        enabled = (card != null || dCard != null) && picked.isNotEmpty()
                    ) { Text("Import ${picked.size} selected") }
                }
            }
        }
    }
}

/** One picker for both kinds of card, credit first then debit, so the debit card is never missing. */
@Composable
private fun AnyCardPicker(cards: List<Card>, debits: List<DebitCard>, ref: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when {
        ref.startsWith("C:") -> cards.firstOrNull { "C:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " $l" } ?: "") }
        ref.startsWith("D:") -> debits.firstOrNull { "D:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " $l" } ?: "") }
        else -> null
    }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(label ?: "Choose a card") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (cards.isNotEmpty()) {
                Text("Credit", Modifier.padding(start = 12.dp, top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                cards.forEach { c ->
                    DropdownMenuItem(text = { Text(c.name + (c.last4?.let { " $it" } ?: "")) }, onClick = { onSelect("C:" + c.id); open = false })
                }
            }
            if (debits.isNotEmpty()) {
                Text("Debit", Modifier.padding(start = 12.dp, top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                debits.forEach { d ->
                    DropdownMenuItem(text = { Text(d.name + (d.last4?.let { " $it" } ?: "")) }, onClick = { onSelect("D:" + d.id); open = false })
                }
            }
        }
    }
}

@Composable
fun TrashPage(
    title: String,
    trash: List<Purchase>,
    expenseTrash: List<Expense>,
    cards: List<Card>,
    onRestore: (Purchase) -> Unit,
    onDeleteForever: (Purchase) -> Unit,
    onRestoreExpense: (Expense) -> Unit,
    onDeleteExpenseForever: (Expense) -> Unit,
    onEmpty: (List<Purchase>, List<Expense>) -> Unit,
    onBack: () -> Unit,
    typeColors: Map<String, Int> = emptyMap(),
    onTypeColorsChanged: () -> Unit = {},
    showTypeFilter: Boolean = false
) {
    var onlyType by remember { mutableStateOf("ALL") }
    var q by remember { mutableStateOf("") }
    val search = q.trim().lowercase()
    fun hit(text: String, amount: Double, date: String) =
        search.isEmpty() || text.lowercase().contains(search) || date.contains(search) || money(amount).contains(search)
    val pShown = if (onlyType == "ALL" || onlyType == "CREDIT") trash.filter { hit(it.description, it.amount - it.refunded, it.purchaseDate) } else emptyList()
    val eShown = expenseTrash.filter {
        (onlyType == "ALL" || (if (it.type == "DEBIT") "DEBIT" else "CASH") == onlyType) && hit(it.merchant, it.amount, it.date)
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ArchiveHeader(title, onBack)
        OutlinedTextField(
            value = q, onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search trash") },
            trailingIcon = { if (q.isNotEmpty()) TextButton(onClick = { q = "" }) { Text("Clear") } }
        )
        if (showTypeFilter) {
            TypeChips(
                selected = onlyType,
                counts = mapOf(
                    "CREDIT" to trash.size,
                    "DEBIT" to expenseTrash.count { it.type == "DEBIT" },
                    "CASH" to expenseTrash.count { it.type != "DEBIT" }
                ),
                colors = typeColors,
                onSelect = { onlyType = it },
                onColorsChanged = onTypeColorsChanged
            )
        }
        if (trash.isEmpty() && expenseTrash.isEmpty()) {
            Text("Trash is empty. Swipe a purchase left, or delete an expense, to move it here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (pShown.isEmpty() && eShown.isEmpty()) {
            Text("Nothing here matches.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        pShown.forEach { p ->
            androidx.compose.runtime.key("p" + p.id) {
                val cardName = cards.firstOrNull { it.id == p.cardId }?.label ?: ""
                TrashCard(
                    title = p.description.ifBlank { "No description" },
                    sub = "${amt(p.amount)} \u2022 ${p.purchaseDate} \u2022 $cardName",
                    onRestore = { onRestore(p) },
                    onDelete = { onDeleteForever(p) }
                )
            }
        }
        eShown.forEach { e ->
            androidx.compose.runtime.key("e" + e.id) {
                TrashCard(
                    title = e.merchant.ifBlank { "No merchant" },
                    sub = "${amt(e.amount)} \u2022 ${e.date} \u2022 ${e.type.lowercase().replaceFirstChar { it.uppercase() }} expense",
                    onRestore = { onRestoreExpense(e) },
                    onDelete = { onDeleteExpenseForever(e) }
                )
            }
        }
        if (pShown.isNotEmpty() || eShown.isNotEmpty()) {
            TextButton(onClick = { onEmpty(pShown, eShown) }) { Text("Empty trash") }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
    }
}

/** One trashed row, shaped like the Invest trash rows: a card with Restore and Delete inside it. */
@Composable
private fun TrashCard(title: String, sub: String, onRestore: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRestore) { Text("Restore") }
            TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
}
