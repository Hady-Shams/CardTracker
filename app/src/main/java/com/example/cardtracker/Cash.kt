package com.example.cardtracker

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.time.LocalDate

private fun numT(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

fun refLabel(ref: String, credits: List<Card>, debits: List<DebitCard>): String = when {
    ref == "CASH" -> "Cash"
    ref.startsWith("D:") -> debits.firstOrNull { "D:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " $l" } ?: "") } ?: "Debit"
    ref.startsWith("C:") -> credits.firstOrNull { "C:" + it.id == ref }?.label ?: "Credit"
    ref.startsWith("I:") -> InvestNames.map[ref] ?: "Investment"
    else -> "Outside"
}

@Composable
fun AmountDialog(title: String, current: Double, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf(numT(current)) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Amount", text, KeyboardType.Decimal) { text = it }
                if (error) Text("Enter a number", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { val v = text.replace(",", "").toDoubleOrNull(); if (v == null) error = true else onSave(v) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CashPage(
    expenses: List<Expense>, transfers: List<Transfer>, start: Double,
    credits: List<Card>, debits: List<DebitCard>,
    onSetBalance: (Double, Double) -> Unit,
    onAddExpense: () -> Unit, onDeposit: () -> Unit, onTransfer: () -> Unit,
    onOpenExpense: (Expense) -> Unit, onEditTransfer: (Transfer) -> Unit,
    sortNewest: Boolean = true, onToggleSort: () -> Unit = {},
    onLineAction: (Char, Int, String) -> Unit = { _, _, _ -> }, onRank: (TxLine, Double) -> Unit = { _, _ -> },
    headerMode: Int = 0, headerCustom: Int = 0, onHeaderColor: () -> Unit = {}, onGroupArchived: (List<TxLine>) -> Unit = {}, sum: SumState? = null,
    markColors: Map<String, Int> = emptyMap()
) {
    val bal = cashBalanceOf(start, expenses, transfers)
    var edit by remember { mutableStateOf(false) }
    if (edit) AmountDialog("Cash", bal, { edit = false }) { onSetBalance(it, bal); edit = false }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WalletCardVisual(
            title = "Cash", last4 = null, badge = null, leftLabel = "BALANCE", leftValue = amtShort(bal),
            rightLabel = "", rightValue = "", ratio = null, footer = "Tap to edit", c1 = C_CASH,
            modifier = Modifier.clickable { edit = true }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddExpense, shape = RoundedCornerShape(20.dp)) { Text("+ Expense") }
            OutlinedButton(onClick = onDeposit, shape = RoundedCornerShape(20.dp)) { Text("+ Deposit") }
            OutlinedButton(onClick = onTransfer, shape = RoundedCornerShape(20.dp)) { Text("Transfer") }
        }
        M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Transactions", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onToggleSort) { Text(if (sortNewest) "Newest first \u2193" else "Oldest first \u2191", style = MaterialTheme.typography.labelMedium) }
                        HeaderColorMenu(onHeaderColor)
                    }
                }
                Text("Tap the name to open, the amount to sum.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val all = mutableListOf<TxLine>()
                expenses.filter { it.type != "DEBIT" && !it.archived }.forEach { e ->
                    all.add(TxLine(e.date, e.merchant.ifBlank { "No merchant" }, "-" + amt(e.amount), -e.amount, 0, false,
                        subSuffix = if (e.photo != null) " \u2022 \uD83D\uDCF7" else "", key = "E" + e.id, rank = e.rank, tie = e.id * 1e-7, flagged = e.flagged,
                        onArchive = { onLineAction('E', e.id, "archive") }, onTrash = { onLineAction('E', e.id, "trash") }, onFlag = { onLineAction('E', e.id, "flag") }) { onOpenExpense(e) })
                }
                transfers.filter { (it.fromRef == "CASH" || it.toRef == "CASH") && !it.archived }.forEach { t ->
                    val out = t.fromRef == "CASH"
                    all.add(TxLine(t.date, (if (out) "To " else "From ") + refLabel(if (out) t.toRef else t.fromRef, credits, debits),
                        (if (out) "-" else "+") + amt(t.amount), if (out) -t.amount else t.amount, 2, false,
                        key = "T" + t.id, rank = t.rank, tie = t.id * 1e-7,
                        onArchive = { onLineAction('T', t.id, "archive") }, onTrash = { onLineAction('T', t.id, "trash") }) { onEditTransfer(t) })
                }
                var cashQuery by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = cashQuery, onValueChange = { cashQuery = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search cash transactions") }
                )
                val cq = cashQuery.trim().lowercase()
                val shownLines = if (cq.isBlank()) all else all.filter {
                    it.name.lowercase().contains(cq) || it.amountText.replace(",", "").contains(cq) || money(it.amountNum).contains(cq)
                }
                if (all.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (shownLines.isEmpty()) Text("Nothing matches this search", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MonthGrouped(shownLines, sortNewest, onRank, accent = when (headerMode) { 1 -> null; 2 -> Color(headerCustom); else -> C_CASH }, onGroupArchived = onGroupArchived, sum = sum, markColors = markColors)
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

/** Deposit into cash from outside, or withdrawal of cash to outside. */
@Composable
fun CashMoveDialog(initial: Transfer?, deposit: Boolean, onDismiss: () -> Unit, onSave: (Transfer) -> Unit, onDelete: (() -> Unit)?, onArchive: (() -> Unit)? = null, cashBalance: Double = 0.0) {
    var amount by remember { mutableStateOf(initial?.amount?.let { numT(it) } ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (deposit) "Cash deposit" else "Cash withdrawal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                if (initial == null && !deposit) {
                    val a0 = amount.replace(",", "").toDoubleOrNull()
                    if (a0 != null && a0 > 0 && a0 > cashBalance)
                        Text("Cash on hand is EGP " + amtShort(cashBalance) + ". This leaves cash at " + amtShort(cashBalance - a0) + ".",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Field("Note", note) { note = it }
                DateField("Date", date, false) { date = it }
                if (error) Text("Please check the amount", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                if (onArchive != null) TextButton(onClick = onArchive) { Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.replace(",", "").toDoubleOrNull()
                if (a == null || a <= 0) error = true
                else onSave(Transfer(id = initial?.id ?: 0, fromRef = if (deposit) "EXT" else "CASH", toRef = if (deposit) "CASH" else "EXT", amount = a, date = date, note = note.trim()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun TransferDialog(
    initial: Transfer?, presetFrom: String?, credits: List<Card>, debits: List<DebitCard>,
    onDismiss: () -> Unit, onSave: (Transfer) -> Unit, onDelete: (() -> Unit)?, onToExpense: (() -> Unit)?, onArchive: (() -> Unit)? = null, lockFrom: Boolean = false,
    invests: List<InvestAccount> = emptyList(), presetTo: String? = null, cashBalance: Double = 0.0
) {
    val fawry = debits.firstOrNull { it.last4 == "0297" } ?: debits.firstOrNull { it.name.contains("fawry", true) } ?: debits.firstOrNull()
    val investRefs = invests.filter { !it.archived || it.id.toString() == initial?.fromRef?.removePrefix("I:") || it.id.toString() == initial?.toRef?.removePrefix("I:") }.map { "I:" + it.id }
    val fromOptions = credits.map { "C:" + it.id } + debits.map { "D:" + it.id } + listOf("CASH") + investRefs
    val inFromDefault = if (presetTo?.startsWith("I:") == true) (debits.firstOrNull()?.let { "D:" + it.id } ?: "CASH") else null
    var from by remember { mutableStateOf(initial?.fromRef ?: presetFrom ?: inFromDefault ?: fromOptions.firstOrNull() ?: "CASH") }
    val billToCredit = initial?.purchaseId != null && initial.toRef.startsWith("C:")  // a card-bill transfer created by Mark paid
    fun toOptionsFor(f: String) = if (f.startsWith("C:")) (debits.map { "D:" + it.id } + if (billToCredit) credits.map { "C:" + it.id }.filter { it != f } else emptyList()) else if (f.startsWith("I:")) (debits.map { "D:" + it.id } + "CASH") else (debits.map { "D:" + it.id } + "CASH" + investRefs).filter { it != f }
    fun defaultTo(f: String): String = if (f.startsWith("C:")) (fawry?.let { "D:" + it.id } ?: "") else if (f == "CASH" || f.startsWith("I:")) debits.firstOrNull()?.let { "D:" + it.id } ?: (if (f == "CASH") "" else "CASH") else "CASH"
    var to by remember { mutableStateOf(initial?.toRef ?: presetTo ?: defaultTo(from)) }
    var amount by remember { mutableStateOf(initial?.amount?.let { numT(it) } ?: "") }
    var pct by remember { mutableStateOf(if (initial != null) (if (initial.amount > 0 && initial.fee > 0) numT(initial.fee / initial.amount * 100) else "0") else "1") }
    var feeText by remember { mutableStateOf(initial?.fee?.let { numT(it) } ?: "") }
    var feeEdited by remember { mutableStateOf(initial != null && initial.fee > 0) }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val amt = amount.replace(",", "").toDoubleOrNull()
    val fromCredit = from.startsWith("C:")
    val fee = if (!fromCredit) 0.0 else if (feeEdited) (feeText.toDoubleOrNull() ?: 0.0) else Math.round((amt ?: 0.0) * (pct.toDoubleOrNull() ?: 0.0)) / 100.0
    @Composable fun Chips(options: List<String>, sel: String, onPick: (String) -> Unit) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { o -> FilterChip(sel == o, { onPick(o) }, { Text(refLabel(o, credits, debits)) }) }
        }
    }
    @Composable fun ChipGroup(label: String?, options: List<String>, sel: String, onPick: (String) -> Unit) {
        if (options.isEmpty()) return
        if (label != null) Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Chips(options, sel, onPick)
    }
    fun cardTypeRows(opts: List<String>): Triple<List<String>, List<String>, List<String>> =
        Triple(opts.filter { it.startsWith("C:") }, opts.filter { it.startsWith("D:") }, opts.filter { it == "CASH" || it.startsWith("I:") })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Transfer" else "Edit transfer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lockFrom) Text("From: " + refLabel(from, credits, debits), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                else Text("From", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!lockFrom) {
                    val pickFrom: (String) -> Unit = { it ->
                        from = it
                        if (it == to || (it.startsWith("C:") && !to.startsWith("D:")) || (it.startsWith("I:") && to.startsWith("I:"))) to = defaultTo(it)
                        feeEdited = false
                        pct = if (it.startsWith("C:")) "1" else "0"
                    }
                    val (fromCredits, fromDebits, fromOther) = cardTypeRows(fromOptions)
                    val headedFrom = fromCredits.isNotEmpty() && fromDebits.isNotEmpty()
                    ChipGroup(if (headedFrom) "Credit" else null, fromCredits, from, pickFrom)
                    ChipGroup(if (headedFrom) "Debit" else null, fromDebits, from, pickFrom)
                    ChipGroup(null, fromOther, from, pickFrom)
                }
                if (lockFrom && !fromCredit) {
                    val others = toOptionsFor(from).filter { it.startsWith("D:") }
                    if (from == "CASH") {
                        if (others.isNotEmpty()) {
                            Text("To: Debit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Chips(others, to) { to = it }
                        }
                    } else {
                        if (others.isNotEmpty()) {
                            Text("To another debit card", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Chips(others, to) { to = it }
                        }
                        Text("To cash", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Chips(listOf("CASH"), to) { to = it }
                    }
                    val invTo = toOptionsFor(from).filter { it.startsWith("I:") }
                    if (invTo.isNotEmpty()) {
                        Text("To Invest", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Chips(invTo, to) { to = it }
                    }
                } else {
                    Text(if (lockFrom) "To a debit card" else "To", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val pickTo: (String) -> Unit = { to = it }
                    val (toCredits, toDebits, toOther) = cardTypeRows(toOptionsFor(from))
                    val headedTo = toCredits.isNotEmpty() && toDebits.isNotEmpty()
                    ChipGroup(if (headedTo) "Credit" else null, toCredits, to, pickTo)
                    ChipGroup(if (headedTo) "Debit" else null, toDebits, to, pickTo)
                    ChipGroup(null, toOther.filter { it == "CASH" }, to, pickTo)
                    ChipGroup("Invest", toOther.filter { it.startsWith("I:") }, to, pickTo)
                }
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                if (initial == null && from == "CASH" && amt != null && amt > 0 && amt > cashBalance)
                    Text("Cash on hand is EGP " + amtShort(cashBalance) + ". This leaves cash at " + amtShort(cashBalance - amt) + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (fromCredit) {
                    Field("Fee % (editable)", pct, KeyboardType.Decimal) { pct = it; feeEdited = false }
                    Field("Fee", if (feeEdited) feeText else numT(fee), KeyboardType.Decimal) { feeText = it; feeEdited = true }
                }
                DateField("Date", date, false) { date = it }
                Field("Note (optional)", note) { note = it }
                if (amt != null && amt > 0 && to.isNotBlank()) {
                    val sb = StringBuilder("What happens:\n")
                    if (fromCredit) {
                        sb.append("- Owed on ${refLabel(from, credits, debits)} goes up by ${amt(amt + fee)}\n")
                        sb.append("- ${refLabel(to, credits, debits)} gets +${amt(amt)}\n")
                        if (fee > 0) sb.append("- Fee ${amt(fee)} is an expense in Fees\n")
                    } else {
                        sb.append("- ${refLabel(from, credits, debits)} -${amt(amt)}\n- ${refLabel(to, credits, debits)} +${amt(amt)}\n")
                    }
                    sb.append("- Not counted as spending")
                    Text(sb.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (onToExpense != null) TextButton(onClick = onToExpense) { Text("Convert to expense") }
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                if (onArchive != null) TextButton(onClick = onArchive) { Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                when {
                    amt == null || amt <= 0 || d == null -> error = "Please check the amount and date"
                    to.isBlank() -> error = "Choose where it goes (add a debit card first)"
                    to == from -> error = "From and To must be different"
                    (from.startsWith("C:") && to.startsWith("I:")) || (from.startsWith("I:") && to.startsWith("C:")) -> error = "Credit cannot go to or from Investment. Move it to a debit card first."
                    from.startsWith("I:") && to.startsWith("I:") -> error = "Choose a debit card or cash"
                    fromCredit && !to.startsWith("D:") && !(billToCredit && to.startsWith("C:")) -> error = "Credit can only go to a debit card"
                    else -> onSave(Transfer(id = initial?.id ?: 0, fromRef = from, toRef = to, amount = amt, fee = fee, date = d.toString(), note = note.trim(),
                        smsKey = initial?.smsKey, purchaseId = initial?.purchaseId, feePurchaseId = initial?.feePurchaseId))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Photo block for the expense and purchase dialogs: Add (camera or gallery), View, Replace, Remove. */
@Composable
fun PhotoField(photo: String?, onChange: (String?) -> Unit) {
    val ctx = LocalContext.current
    var viewing by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var tmp by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        MainActivity.suppress = false
        val f = tmp
        if (ok && f != null) Photos.importFrom(ctx, Uri.fromFile(f))?.let { onChange(it) }
        f?.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        MainActivity.suppress = false
        if (uri != null) Photos.importFrom(ctx, uri)?.let { onChange(it) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Photo", Modifier.weight(1f))
        if (photo != null) {
            TextButton(onClick = { viewing = true }) { Text("View") }
            TextButton(onClick = { choosing = true }) { Text("Replace") }
            TextButton(onClick = { onChange(null) }) { Text("Remove") }
        } else TextButton(onClick = { choosing = true }) { Text("Add") }
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Photo") },
        text = {
            Column {
                TextButton(onClick = {
                    choosing = false
                    val f = Photos.tempFile(ctx); tmp = f
                    MainActivity.suppress = true
                    camera.launch(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f))
                }) { Text("Take a photo") }
                TextButton(onClick = { choosing = false; MainActivity.suppress = true; gallery.launch("image/*") }) { Text("Choose from gallery") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } }
    )
    if (viewing && photo != null) {
        val bmp = remember(photo) { Photos.load(ctx, photo) }
        // Full screen, with pinch to zoom and drag to pan. The picture is clamped to its own edges,
        // so it can never be dragged off the screen. Close is at the top right, and back also closes.
        var zoom by remember { mutableStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val zoomState = rememberTransformableState { scaleChange, panChange, _ ->
            val next = (zoom * scaleChange).coerceIn(1f, 6f)
            zoom = next
            pan = if (next <= 1.0001f) Offset.Zero else pan + panChange
        }
        Dialog(onDismissRequest = { viewing = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                if (bmp != null) {
                    Image(
                        bmp.asImageBitmap(), null,
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                val maxX = size.width * (zoom - 1f) / 2f
                                val maxY = size.height * (zoom - 1f) / 2f
                                translationX = pan.x.coerceIn(-maxX, maxX)
                                translationY = pan.y.coerceIn(-maxY, maxY)
                            }
                            .transformable(zoomState),
                        contentScale = ContentScale.Fit
                    )
                } else Text("Photo file not found", color = Color.White)
                Box(Modifier.fillMaxSize().padding(8.dp)) {
                    TextButton(onClick = { viewing = false }, modifier = Modifier.align(Alignment.TopEnd)) {
                        Text("Close", color = Color.White)
                    }
                }
            }
        }
    }
}
