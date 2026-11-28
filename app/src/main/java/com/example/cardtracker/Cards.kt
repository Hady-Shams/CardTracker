package com.example.cardtracker

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun num(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
private fun whole(v: Double) = money(v).substringBefore('.')

val DEBIT_COLORS = listOf(0xFF2F7BFF.toInt(), 0xFFF26B3A.toInt(), 0xFF4CC9A0.toInt(), 0xFFF7B731.toInt(), 0xFFB39DDB.toInt())
val CREDIT_GRADS = listOf(0xFFE5622F, 0xFF5B6CFF, 0xFF2E9E7A, 0xFFB06AD8)

fun debitBalance(c: DebitCard, deposits: List<DebitDeposit>, expenses: List<Expense>): Double =
    c.startBalance + deposits.filter { it.cardId == c.id }.sumOf { it.amount } - expenses.filter { it.debitCardId == c.id }.sumOf { it.amount }

@Composable
fun CardsSwitch(active: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(3.dp)) {
        listOf("Credit", "Debit").forEachIndexed { i, l ->
            Box(
                Modifier.weight(1f).background(if (i == active) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(21.dp))
                    .clickable { onChange(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(l, fontWeight = if (i == active) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Wallet-style card visual. */
@Composable
fun WalletCardVisual(
    title: String, last4: String?, badge: String?, leftLabel: String, leftValue: String,
    rightLabel: String, rightValue: String, ratio: Float?, footer: String, c1: Color
) {
    val c2 = Color(c1.red * 0.45f, c1.green * 0.45f, c1.blue * 0.45f, 1f)
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(c1, c2)), RoundedCornerShape(26.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (last4 != null) Text("**** $last4", color = Color.White, fontSize = 12.sp)
                if (badge != null) Text(badge, color = Color(0xFF3B2E00), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp).background(Color(0xFFF7D07A), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
        Box(Modifier.width(38.dp).height(28.dp).background(Color(0xFFF7D07A), RoundedCornerShape(8.dp)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Column {
                Text(leftLabel, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                Text(leftValue, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 1)
            }
            if (rightLabel.isNotEmpty()) Column(horizontalAlignment = Alignment.End) {
                Text(rightLabel, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                Text(rightValue, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            }
        }
        if (ratio != null) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x55000000), RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth(ratio.coerceIn(0.02f, 1f)).height(8.dp).background(Color(0xFFF7D07A), RoundedCornerShape(4.dp)))
            }
        }
        Text(footer, color = Color(0xFFE8E8EE), fontSize = 10.sp)
    }
}

@Composable
fun PagerDots(count: Int, current: Int) {
    if (count < 2) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            Box(Modifier.padding(horizontal = 3.dp).size(if (i == current) 8.dp else 6.dp)
                .background(if (i == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
fun EditAmountBox(title: String, current: Double, hint: String, resetLabel: String?, onSave: (Double) -> Unit, onReset: (() -> Unit)?) {
    var text by remember(title, current) { mutableStateOf(num(current)) }
    M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                TextButton(onClick = { text.toDoubleOrNull()?.let(onSave) }) { Text("Save", fontWeight = FontWeight.Bold) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (resetLabel != null && onReset != null) OutlinedButton(onClick = onReset) { Text(resetLabel) }
            }
        }
    }
}

/** Swipeable credit card visuals plus the Edit owed box of the card on screen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CreditCarousel(list: List<CardSummary>, selected: Int, onSelect: (Int) -> Unit, onSetOwed: (Card, Double?) -> Unit) {
    if (list.isEmpty()) return
    val pager = rememberPagerState(initialPage = selected.coerceIn(0, list.size - 1), pageCount = { list.size })
    LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(pager, pageSpacing = 12.dp) { i ->
            val s = list[i]
            val limit = s.card.creditLimit
            WalletCardVisual(
                title = s.card.name, last4 = s.card.last4, badge = if (s.owedOverridden) "edited" else null,
                leftLabel = "OWED", leftValue = whole(s.remaining), rightLabel = "AVAILABLE", rightValue = whole(s.available),
                ratio = if (limit > 0) (s.remaining / limit).toFloat() else 0f, footer = "Limit ${whole(limit)}",
                c1 = s.card.color?.let { Color(it) } ?: Color(CREDIT_GRADS[i % CREDIT_GRADS.size])
            )
        }
        PagerDots(list.size, pager.currentPage)
        val s = list[pager.currentPage.coerceIn(0, list.size - 1)]
        EditAmountBox(
            "Edit owed for ${s.card.label}", s.remaining, "Default from purchases: ${whole(s.owedDefault)}",
            if (s.owedOverridden) "Reset to default" else null,
            onSave = { v -> onSetOwed(s.card, if (Math.abs(v - s.owedDefault) < 0.005) null else v) },
            onReset = { onSetOwed(s.card, null) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DebitPage(
    cards: List<DebitCard>, deposits: List<DebitDeposit>, expenses: List<Expense>,
    onAdd: () -> Unit, onEdit: (DebitCard) -> Unit, onSetBalance: (DebitCard, Double, Double) -> Unit,
    onImport: (DebitCard) -> Unit, onOpenExpense: (Expense) -> Unit,
    onAddDeposit: (DebitCard) -> Unit = {}, onEditDeposit: (DebitDeposit) -> Unit = {}
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val pager = rememberPagerState(pageCount = { cards.size })
        cards.getOrNull(pager.currentPage)?.let { sc ->
            Column {
                Text("Balance of ${sc.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("EGP ${money(debitBalance(sc, deposits, expenses))}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        if (cards.isEmpty()) {
            Text("No debit cards yet. Add your debit cards with their balance. Set the SMS sender and last 4 digits so bank messages go to the right card.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            HorizontalPager(pager, pageSpacing = 12.dp) { i ->
                val c = cards[i]
                WalletCardVisual(
                    title = c.name, last4 = c.last4, badge = if (c.autoImport) "auto import" else null,
                    leftLabel = "BALANCE", leftValue = whole(debitBalance(c, deposits, expenses)), rightLabel = "", rightValue = "",
                    ratio = null, footer = if (c.smsSender.isNullOrBlank()) "No SMS sender set" else "SMS: ${c.smsSender}", c1 = Color(c.color)
                )
            }
            PagerDots(cards.size, pager.currentPage)
            val c = cards[pager.currentPage.coerceIn(0, cards.size - 1)]
            val bal = debitBalance(c, deposits, expenses)
            val dep = deposits.filter { it.cardId == c.id }.sumOf { it.amount }
            val spent = expenses.filter { it.debitCardId == c.id }.sumOf { it.amount }
            EditAmountBox("Edit balance for ${c.name}${if (c.last4 != null) " ${c.last4}" else ""}", bal,
                "Start ${whole(c.startBalance)} + deposits ${whole(dep)} - spent ${whole(spent)}", null,
                onSave = { onSetBalance(c, it, bal) }, onReset = null)
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Transactions", fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterVertically))
                        Button(onClick = { onAddDeposit(c) }, shape = RoundedCornerShape(20.dp)) { Text("+ Deposit") }
                    }
                    data class Line(val date: String, val name: String, val amount: Double, val e: Expense?, val d: DebitDeposit? = null)
                    val lines = (expenses.filter { it.debitCardId == c.id }.map { Line(it.date, it.merchant.ifBlank { "No merchant" }, -it.amount, it) } +
                        deposits.filter { it.cardId == c.id }.map { Line(it.date, it.label.ifBlank { "Deposit" }, it.amount, null, it) })
                        .sortedByDescending { it.date }.take(6)
                    if (lines.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    lines.forEach { l ->
                        Row(Modifier.fillMaxWidth().clickable { l.e?.let(onOpenExpense); l.d?.let(onEditDeposit) }, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(l.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(l.date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text((if (l.amount > 0) "+" else "") + money(l.amount), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold,
                                color = if (l.amount > 0) C_CASH else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { onEdit(c) }) { Text("Edit card") }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
fun DebitCardDialog(initial: DebitCard?, onDismiss: () -> Unit, onSave: (DebitCard) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var sender by remember { mutableStateOf(initial?.smsSender ?: "") }
    var balance by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(initial?.color ?: DEBIT_COLORS[0]) }
    var auto by remember { mutableStateOf(initial?.autoImport ?: true) }
    var dep by remember { mutableStateOf(initial?.depositsAdd ?: true) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add debit card" else "Edit debit card") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Card name", name) { name = it }
                Field("Last 4 digits", last4, KeyboardType.Number) { last4 = it.filter { ch -> ch.isDigit() }.take(4) }
                Field("SMS sender (as in your messages)", sender) { sender = it }
                if (initial == null) Field("Current balance (EGP)", balance, KeyboardType.Decimal) { balance = it }
                Text("Color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ColorPicker(color, { color = it })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Import this card's SMS automatically", Modifier.weight(1f)); Switch(auto, { auto = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Deposits and salary add to the balance", Modifier.weight(1f)); Switch(dep, { dep = it })
                }
                Text("Messages from the sender that mention these 4 digits go to this card. Purchases subtract, deposits add.", style = MaterialTheme.typography.bodySmall)
                if (error) Text("Enter a name${if (initial == null) " and a balance" else ""}", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete card", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val b = if (initial == null) balance.replace(",", "").toDoubleOrNull() else initial.startBalance
                if (name.isBlank() || b == null) error = true
                else onSave(DebitCard(id = initial?.id ?: 0, name = name.trim(), last4 = last4.ifBlank { null }, smsSender = sender.trim().ifBlank { null },
                    startBalance = b, color = color, autoImport = auto, depositsAdd = dep, sortOrder = initial?.sortOrder ?: 0))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DebitImportDialog(cards: List<DebitCard>, initial: DebitCard?, onImport: (DebitCard, Int) -> Unit, onDismiss: () -> Unit) {
    var sel by remember { mutableStateOf(initial ?: cards.firstOrNull()) }
    var days by remember { mutableStateOf(90) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import SMS") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cards.isEmpty()) Text("Add a debit card first (with its SMS sender and last 4 digits).")
                else {
                    Text("Card", style = MaterialTheme.typography.bodySmall)
                    cards.forEach { c -> FilterChip(sel?.id == c.id, { sel = c }, { Text("${c.name} ${c.last4 ?: ""}  (${c.smsSender ?: "no sender"})") }) }
                    Text("How far back", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(30 to "30 days", 90 to "90 days", 365 to "1 year").forEach { (d, l) -> FilterChip(days == d, { days = d }, { Text(l) }) }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = sel != null, onClick = { sel?.let { onImport(it, days) } }) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ImportReportDialog(st: ImportStats, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import result") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Scanned ${st.scanned} messages", style = MaterialTheme.typography.bodySmall)
                listOf("Credit added" to st.creditAdded, "Debit added" to st.debitAdded, "Deposits added" to st.depositAdded,
                    "Already imported" to st.duplicate, "Skipped" to (st.unparsed + st.ignored)).forEach { (n, v) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(n); Text("$v", fontWeight = FontWeight.Bold)
                    }
                }
                if (st.otherSenders > 0) Text("${st.otherSenders} messages from other senders were not read.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (st.skipped.isNotEmpty()) {
                    Text("Skipped messages", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    st.skipped.take(40).forEach { s ->
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(10.dp)) {
                            Text(s.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(s.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun DepositDialog(card: DebitCard, initial: DebitDeposit?, onDismiss: () -> Unit, onSave: (DebitDeposit) -> Unit, onDelete: (() -> Unit)?) {
    var amount by remember { mutableStateOf(initial?.amount?.let { num(it) } ?: "") }
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: java.time.LocalDate.now().toString()) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add deposit to ${card.name}" else "Edit deposit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                Field("Note (salary, transfer...)", label) { label = it }
                DateField("Date", date, false) { date = it }
                if (error) Text("Please check the amount", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete deposit", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.replace(",", "").toDoubleOrNull()
                if (a == null || a <= 0) error = true
                else onSave(DebitDeposit(id = initial?.id ?: 0, cardId = card.id, amount = a, date = date, label = label.trim(), smsKey = initial?.smsKey))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Free color choice: preview, hex box, hue / saturation / brightness sliders and a few quick colors. */
@Composable
fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    val hsv = remember(color) { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    var hex by remember(color) { mutableStateOf(String.format("%06X", color and 0xFFFFFF)) }
    fun push(h: Float, s: Float, v: Float) = onChange(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)) or (0xFF shl 24))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).background(Color(color), RoundedCornerShape(20.dp)))
            androidx.compose.material3.OutlinedTextField(
                value = hex, onValueChange = { t ->
                    val h = t.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                    hex = h
                    if (h.length == 6) onChange(h.toInt(16) or (0xFF shl 24))
                },
                label = { Text("Hex") }, prefix = { Text("#") }, singleLine = true, modifier = Modifier.weight(1f)
            )
        }
        Text("Hue", style = MaterialTheme.typography.labelSmall)
        androidx.compose.material3.Slider(hsv[0], { push(it, hsv[1].coerceAtLeast(0.05f), hsv[2].coerceAtLeast(0.2f)) }, valueRange = 0f..360f)
        Text("Saturation", style = MaterialTheme.typography.labelSmall)
        androidx.compose.material3.Slider(hsv[1], { push(hsv[0], it, hsv[2]) }, valueRange = 0f..1f)
        Text("Brightness", style = MaterialTheme.typography.labelSmall)
        androidx.compose.material3.Slider(hsv[2], { push(hsv[0], hsv[1], it) }, valueRange = 0f..1f)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DEBIT_COLORS.forEach { c -> Box(Modifier.size(26.dp).background(Color(c), RoundedCornerShape(13.dp)).clickable { onChange(c) }) }
        }
    }
}

@Composable
fun HeaderPill(text: String, filled: Boolean, onClick: () -> Unit) {
    val bg = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.padding(start = 6.dp).background(bg, RoundedCornerShape(16.dp)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
}
