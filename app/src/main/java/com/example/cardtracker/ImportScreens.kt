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

/** Full-screen screen: choose which card each sender belongs to, or open a sender to pick single messages. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ImportDialog(
    senders: List<SenderInfo>,
    cards: List<Card>,
    debitCards: List<DebitCard> = emptyList(),
    debitMode: Boolean = false,
    otherUse: (String) -> String? = { null },
    onCancel: () -> Unit,
    onAddCard: () -> Unit,
    onPickMessages: (String) -> Unit,
    onConfirm: (Map<String, Int?>, Int) -> Unit
) {
    val mapping = remember {
        mutableStateMapOf<String, Int?>().apply {
            senders.forEach { s -> put(s.address, (if (debitMode) SmsImporter.matchDebit(debitCards, s.address).firstOrNull()?.id else SmsImporter.matchCards(cards, s.address).firstOrNull()?.id)) }
        }
    }
    var filter by remember { mutableStateOf("") }
    var periodMode by remember { mutableStateOf(0) }
    var nDays by remember { mutableStateOf("30") }
    var fromDate by remember { mutableStateOf("") }
    fun dmy(t: String): java.time.LocalDate? = runCatching { java.time.LocalDate.parse(t.trim(), java.time.format.DateTimeFormatter.ofPattern("d-M-yyyy")) }.getOrNull()
    val days: Int? = if (periodMode == 0) nDays.toIntOrNull()?.takeIf { it in 1..3650 }
    else dmy(fromDate)?.let { (java.time.temporal.ChronoUnit.DAYS.between(it, java.time.LocalDate.now()) + 1).toInt().takeIf { d -> d in 1..3650 } }
    val shown = senders.filter {
        filter.isBlank() || it.address.contains(filter, true) || it.lastBody.contains(filter, true)
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Import SMS", style = MaterialTheme.typography.headlineSmall)

                if (if (debitMode) debitCards.isEmpty() else cards.isEmpty()) {
                    M3Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (debitMode) "You have no debit cards yet" else "You have no cards yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Purchases are saved on a card, so add your cards first (for example QNB and valU). " +
                                    "Then come back here and choose which sender, like QNB or valU, belongs to which card.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = onAddCard) { Text(if (debitMode) "Add debit card" else "Add card") }
                        }
                    }
                } else {
                    Text(
                        "1. For each bank sender, choose the card its messages belong to.\n" +
                            "2. Leave every other sender on \"Ignore this sender\" and the app will not read it.\n" +
                            "3. Tap \"Pick messages\" if you only want some of a sender's messages.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                OutlinedTextField(
                    value = filter, onValueChange = { filter = it },
                    label = { Text("Search sender or text") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (shown.isEmpty()) item { Text("No messages found in the last 90 days.") }
                    items(shown, key = { it.address }) { s ->
                        Column {
                            Text("${s.address}  (${s.count})", fontWeight = FontWeight.SemiBold)
                            Text(
                                s.lastBody.replace("\n", " ").take(110),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            otherUse(s.address)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (debitMode) DebitPicker(debitCards, mapping[s.address], "Ignore this sender") { mapping[s.address] = it }
                                else CardPicker(cards, mapping[s.address], "Ignore this sender") { mapping[s.address] = it }
                                TextButton(onClick = { onPickMessages(s.address) }) { Text("Pick messages") }
                            }
                            HorizontalDivider(Modifier.padding(top = 6.dp))
                        }
                    }
                }

                Text("Period to import", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = periodMode == 0, onClick = { periodMode = 0 }, label = { Text("Last") })
                    OutlinedTextField(value = nDays, onValueChange = { nDays = it.filter { ch -> ch.isDigit() }.take(4) }, singleLine = true, modifier = Modifier.width(76.dp))
                    Text("days")
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = periodMode == 1, onClick = { periodMode = 1 }, label = { Text("From date") })
                    var pickDate by remember { mutableStateOf(false) }
                    Box {
                        OutlinedTextField(value = fromDate, onValueChange = {}, readOnly = true, singleLine = true,
                            placeholder = { Text("Tap to pick") }, modifier = Modifier.width(130.dp))
                        Box(Modifier.matchParentSize().clickable { periodMode = 1; pickDate = true })
                    }
                    if (pickDate) {
                        val init = dmy(fromDate) ?: java.time.LocalDate.now()
                        val dpState = rememberDatePickerState(
                            initialSelectedDateMillis = init.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
                        )
                        DatePickerDialog(
                            onDismissRequest = { pickDate = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    dpState.selectedDateMillis?.let {
                                        fromDate = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                                            .format(java.time.format.DateTimeFormatter.ofPattern("d-M-yyyy"))
                                    }
                                    pickDate = false
                                }) { Text("OK") }
                            },
                            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } }
                        ) { DatePicker(state = dpState) }
                    }
                    Text(if (periodMode == 0 || days != null) "" else "pick a date", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text("Cancel") }
                    Button(onClick = { days?.let { onConfirm(mapping.toMap(), it) } }, enabled = (if (debitMode) debitCards.isNotEmpty() else cards.isNotEmpty()) && days != null) {
                        Text("Save & import")
                    }
                }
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
    debitMode: Boolean = false,
    onBack: () -> Unit,
    onImport: (Card, List<SmsMsg>) -> Unit,
    onImportDebit: ((DebitCard, List<SmsMsg>) -> Unit)? = null
) {
    val selected = remember { mutableStateMapOf<Long, Boolean>() }
    var cardId by remember { mutableStateOf(if (debitMode) SmsImporter.matchDebit(debitCards, sender).firstOrNull()?.id else SmsImporter.matchCards(cards, sender).firstOrNull()?.id) }
    var query by remember { mutableStateOf("") }
    val shown = messages.filter { query.isBlank() || it.body.contains(query, ignoreCase = true) }
    val picked = messages.filter { selected[it.id] == true }
    val card = cards.firstOrNull { it.id == cardId }
    val dCard = debitCards.firstOrNull { it.id == cardId }

    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Messages from $sender", style = MaterialTheme.typography.titleLarge)
                Text("Tick the messages to import (last 90 days).", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                    Text("Add to card:", Modifier.padding(top = 12.dp, end = 4.dp))
                    if (debitMode) DebitPicker(debitCards, cardId, "Choose a card") { cardId = it }
                    else CardPicker(cards, cardId, "Choose a card") { cardId = it }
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
                        onClick = { if (debitMode) dCard?.let { onImportDebit?.invoke(it, picked) } else card?.let { onImport(it, picked) } },
                        enabled = (card != null || dCard != null) && picked.isNotEmpty()
                    ) { Text("Import ${picked.size} selected") }
                }
            }
        }
    }
}

@Composable
fun TrashDialog(
    trash: List<Purchase>,
    expenseTrash: List<Expense>,
    cards: List<Card>,
    onRestore: (Purchase) -> Unit,
    onDeleteForever: (Purchase) -> Unit,
    onRestoreExpense: (Expense) -> Unit,
    onDeleteExpenseForever: (Expense) -> Unit,
    onEmpty: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trash") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (trash.isEmpty() && expenseTrash.isEmpty()) item { Text("Trash is empty. Swipe a purchase left, or delete an expense, to move it here.") }
                items(trash, key = { it.id }) { p ->
                    Column {
                        val cardName = cards.firstOrNull { it.id == p.cardId }?.label ?: ""
                        Text(p.description.ifBlank { "No description" }, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${money(p.amount)} • ${p.purchaseDate} • $cardName",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            TextButton(onClick = { onRestore(p) }) { Text("Restore") }
                            TextButton(onClick = { onDeleteForever(p) }) {
                                Text("Delete forever", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
                items(expenseTrash, key = { "e" + it.id }) { e ->
                    Column {
                        Text(e.merchant.ifBlank { "No merchant" }, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${money(e.amount)} \u2022 ${e.date} \u2022 ${e.type.lowercase().replaceFirstChar { it.uppercase() }} expense",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            TextButton(onClick = { onRestoreExpense(e) }) { Text("Restore") }
                            TextButton(onClick = { onDeleteExpenseForever(e) }) {
                                Text("Delete forever", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { if (trash.isNotEmpty() || expenseTrash.isNotEmpty()) TextButton(onClick = onEmpty) { Text("Empty trash") } }
    )
}
