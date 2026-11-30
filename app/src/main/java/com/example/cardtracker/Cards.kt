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

fun debitBalance(c: DebitCard, deposits: List<DebitDeposit>, expenses: List<Expense>, transfers: List<Transfer> = emptyList()): Double =
    debitBalanceOf(c, deposits, expenses, transfers)

@Composable
fun CardsSwitch(active: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(3.dp)) {
        listOf("Credit", "Debit", "Cash").forEachIndexed { i, l ->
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
    rightLabel: String, rightValue: String, ratio: Float?, footer: String, c1: Color, modifier: Modifier = Modifier,
    footer2: String = "", footer2Color: Color = Color(0xFFE8E8EE), action: Pair<String, () -> Unit>? = null
) {
    val c2 = Color(c1.red * 0.45f, c1.green * 0.45f, c1.blue * 0.45f, 1f)
    Column(
        modifier.fillMaxWidth().background(Brush.linearGradient(listOf(c1, c2)), RoundedCornerShape(26.dp)).padding(20.dp),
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(footer, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                if (footer2.isNotEmpty()) Text(footer2, color = footer2Color, fontSize = 10.sp, fontWeight = if (footer2Color != Color(0xFFE8E8EE)) FontWeight.Bold else FontWeight.Normal)
            }
            if (action != null) Box(
                Modifier.background(Color(0xFFF7D07A), RoundedCornerShape(14.dp)).clickable { action.second() }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text(action.first, color = Color(0xFF3B2E00), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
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


/** One row in a Debit/Cash transactions list or an archive section. kind: 0 normal, 1 money in, 2 transfer. */
data class TxLine(val date: String, val name: String, val amountText: String, val amountNum: Double, val kind: Int, val archived: Boolean, val subSuffix: String = "", val onClick: () -> Unit)

fun monthTitle(key: String): String = runCatching {
    java.time.YearMonth.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))
}.getOrDefault(key)

@Composable
fun TxRow(l: TxLine, dim: Boolean = false) {
    val nameCol = if (dim || l.kind == 2) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val amtCol = when {
        dim || l.kind == 2 -> MaterialTheme.colorScheme.onSurfaceVariant
        l.kind == 1 -> C_CASH
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(Modifier.fillMaxWidth().clickable { l.onClick() }, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text((if (l.kind == 2) "\u2194 " else "") + l.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (dim) FontWeight.Normal else FontWeight.SemiBold, color = nameCol)
            Text(l.date + l.subSuffix, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(l.amountText, maxLines = 1, softWrap = false, fontWeight = if (dim) FontWeight.Normal else FontWeight.Bold, color = amtCol)
    }
}

@Composable
fun GroupHeader(open: Boolean, title: String, right: String, sub: Boolean = false, indent: Int = 0, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onToggle() }.padding(start = indent.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (open) "\u25BE " else "\u25B8 ", color = if (sub) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (sub) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.weight(1f))
        if (right.isNotEmpty()) Text(right, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Transactions grouped by calendar month, newest first; the newest month starts open. */
@Composable
fun MonthGrouped(lines: List<TxLine>) {
    val groups = lines.groupBy { it.date.take(7) }.toSortedMap(compareByDescending { it })
    val toggled = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val firstKey = groups.keys.firstOrNull()
    groups.forEach { (k, ls) ->
        val open = toggled[k] ?: (k == firstKey)
        val net = ls.sumOf { it.amountNum }
        GroupHeader(open, monthTitle(k) + if (open) "" else "  (${ls.size})", (if (net > 0) "+" else "") + money(net)) { toggled[k] = !open }
        if (open) ls.forEach { TxRow(it) }
    }
}

/** Collapsible archive: year groups, then month groups inside; rows dimmed. Archiving never changes the math. */
@Composable
fun ArchiveSection(lines: List<TxLine>) {
    if (lines.isEmpty()) return
    androidx.compose.material3.HorizontalDivider()
    var open by remember { mutableStateOf(false) }
    GroupHeader(open, "Archive (${lines.size})", "", sub = true) { open = !open }
    if (open) {
        val years = lines.groupBy { it.date.take(4) }.toSortedMap(compareByDescending { it })
        val yTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
        val mTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
        val firstY = years.keys.first()
        years.forEach { (y, yl) ->
            val yOpen = yTog[y] ?: (y == firstY)
            GroupHeader(yOpen, "$y  (${yl.size})", "", sub = true, indent = 12) { yTog[y] = !yOpen }
            if (yOpen) {
                val months = yl.groupBy { it.date.take(7) }.toSortedMap(compareByDescending { it })
                val firstM = months.keys.first()
                months.forEach { (m, ml) ->
                    val mOpen = mTog[m] ?: (m == firstM)
                    GroupHeader(mOpen, monthTitle(m) + "  (${ml.size})", "", sub = true, indent = 24) { mTog[m] = !mOpen }
                    if (mOpen) ml.forEach { TxRow(it, dim = true) }
                }
            }
        }
    }
}

/** Swipeable credit card visuals. Tap opens the full edit screen; Mark paid sits on the card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CreditCarousel(list: List<CardSummary>, selected: Int, today: java.time.LocalDate, onSelect: (Int) -> Unit, onEdit: (CardSummary) -> Unit, onPay: (CardSummary) -> Unit) {
    if (list.isEmpty()) return
    val pager = rememberPagerState(initialPage = selected.coerceIn(0, list.size - 1), pageCount = { list.size })
    LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(pager, pageSpacing = 12.dp) { i ->
            val s = list[i]
            val limit = s.card.creditLimit
            val days = s.dueDate?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
            val dueText = when {
                s.dueDate == null -> "Nothing due"
                s.overdue -> "Overdue by ${-days!!} days: ${money(s.dueAmount)}"
                days == 0L -> "Due today: ${money(s.dueAmount)}"
                else -> "Next due ${money(s.dueAmount)} by ${s.dueDate}"
            }
            WalletCardVisual(
                title = s.card.name, last4 = s.card.last4, badge = if (s.owedOverridden) "edited" else null,
                leftLabel = "OWED", leftValue = whole(s.remaining), rightLabel = "AVAILABLE", rightValue = whole(s.available),
                ratio = if (limit > 0) (s.remaining / limit).toFloat() else 0f, footer = "Limit ${whole(limit)}",
                footer2 = dueText, footer2Color = if (s.overdue) Color(0xFFFF8A80) else Color(0xFFE8E8EE),
                action = if (s.dueItems.isNotEmpty()) ("Mark paid" to { onPay(s) }) else null,
                c1 = s.card.color?.let { Color(it) } ?: Color(CREDIT_GRADS[i % CREDIT_GRADS.size]),
                modifier = Modifier.clickable { onEdit(s) }
            )
        }
        PagerDots(list.size, pager.currentPage)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DebitPage(
    cards: List<DebitCard>, deposits: List<DebitDeposit>, expenses: List<Expense>, transfers: List<Transfer>,
    creditCards: List<Card>, selected: Int, onSelect: (Int) -> Unit,
    onTransfer: (DebitCard) -> Unit, onEditTransfer: (Transfer) -> Unit,
    onEdit: (DebitCard) -> Unit, onOpenExpense: (Expense) -> Unit,
    onAddExpense: (DebitCard) -> Unit,
    onAddDeposit: (DebitCard) -> Unit = {}, onEditDeposit: (DebitDeposit) -> Unit = {}
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val pager = rememberPagerState(initialPage = selected.coerceIn(0, (cards.size - 1).coerceAtLeast(0)), pageCount = { cards.size })
        LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
        if (cards.isEmpty()) {
            Text("No debit cards yet. Add your debit cards with their balance. Set the SMS sender and last 4 digits so bank messages go to the right card.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            HorizontalPager(pager, pageSpacing = 12.dp) { i ->
                val c = cards[i]
                WalletCardVisual(
                    title = c.name, last4 = c.last4, badge = if (c.autoImport) "auto import" else null,
                    leftLabel = "BALANCE", leftValue = whole(debitBalance(c, deposits, expenses, transfers)), rightLabel = "", rightValue = "",
                    ratio = null, footer = if (c.smsSender.isNullOrBlank()) "No SMS sender set" else "SMS: ${c.smsSender}", c1 = Color(c.color),
                    modifier = Modifier.clickable { onEdit(c) }
                )
            }
            PagerDots(cards.size, pager.currentPage)
            val c = cards[pager.currentPage.coerceIn(0, cards.size - 1)]
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAddExpense(c) }, shape = RoundedCornerShape(20.dp)) { Text("+ Expense") }
                OutlinedButton(onClick = { onAddDeposit(c) }, shape = RoundedCornerShape(20.dp)) { Text("+ Deposit") }
                OutlinedButton(onClick = { onTransfer(c) }, shape = RoundedCornerShape(20.dp)) { Text("Transfer") }
            }
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Transactions", fontWeight = FontWeight.Bold)
                    val all = mutableListOf<TxLine>()
                    expenses.filter { it.debitCardId == c.id }.forEach { e ->
                        all.add(TxLine(e.date, e.merchant.ifBlank { "No merchant" }, "-" + money(e.amount), -e.amount, 0, e.archived) { onOpenExpense(e) })
                    }
                    deposits.filter { it.cardId == c.id }.forEach { d ->
                        all.add(TxLine(d.date, d.label.ifBlank { "Deposit" }, "+" + money(d.amount), d.amount, 1, d.archived) { onEditDeposit(d) })
                    }
                    transfers.filter { it.fromRef == "D:" + c.id || it.toRef == "D:" + c.id }.forEach { t ->
                        val out = t.fromRef == "D:" + c.id
                        all.add(TxLine(t.date, (if (out) "To " else "From ") + refLabel(if (out) t.toRef else t.fromRef, creditCards, cards),
                            (if (out) "-" else "+") + money(t.amount), if (out) -t.amount else t.amount, 2, t.archived) { onEditTransfer(t) })
                    }
                    val active = all.filter { !it.archived }.sortedByDescending { it.date }
                    val arch = all.filter { it.archived }.sortedByDescending { it.date }
                    if (active.isEmpty() && arch.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MonthGrouped(active)
                    ArchiveSection(arch)
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
fun DebitCardDialog(initial: DebitCard?, currentBalance: Double? = null, onSaveBalance: ((Double) -> Unit)? = null, onDismiss: () -> Unit, onSave: (DebitCard) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var sender by remember { mutableStateOf(initial?.smsSender ?: "") }
    var balance by remember { mutableStateOf(if (initial == null) "" else currentBalance?.let { num(it) } ?: "") }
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
                if (initial == null || onSaveBalance != null) Field("Current balance (EGP)", balance, KeyboardType.Decimal) { balance = it }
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
                val b = balance.replace(",", "").toDoubleOrNull()
                val needBalance = initial == null || onSaveBalance != null
                if (name.isBlank() || (needBalance && b == null)) error = true
                else {
                    onSave(DebitCard(id = initial?.id ?: 0, name = name.trim(), last4 = last4.ifBlank { null }, smsSender = sender.trim().ifBlank { null },
                        startBalance = initial?.startBalance ?: b!!, color = color, autoImport = auto, depositsAdd = dep, sortOrder = initial?.sortOrder ?: 0))
                    if (initial != null && b != null && b != currentBalance) onSaveBalance?.invoke(b)
                }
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
fun DepositDialog(card: DebitCard, initial: DebitDeposit?, onDismiss: () -> Unit, onSave: (DebitDeposit) -> Unit, onDelete: (() -> Unit)?, onArchive: (() -> Unit)? = null) {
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
                if (onArchive != null) TextButton(onClick = onArchive) { Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary) }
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
