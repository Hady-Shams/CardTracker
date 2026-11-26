package com.example.cardtracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = when {
                Build.VERSION.SDK_INT >= 31 ->
                    if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

fun money(x: Double): String = String.format(Locale.US, "%,.2f", x)

private val SMS_PERMISSIONS = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)

private fun smsGranted(ctx: android.content.Context) = SMS_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
}

// ---------- Main screen ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel = viewModel()) {
    val ctx = LocalContext.current
    val cards by vm.cards.collectAsState()
    val purchases by vm.purchases.collectAsState()
    val smsLog by vm.smsLog.collectAsState()
    val message by vm.message.collectAsState()
    val senderList by vm.senders.collectAsState()
    val today = LocalDate.now()
    val summaries = cards.map { Calculator.summarize(it, purchases, today) }

    var showCardDialog by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<Card?>(null) }
    var purchaseTarget by remember { mutableStateOf<Pair<Card, Purchase?>?>(null) }
    var expandedId by remember { mutableStateOf<Int?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var hasSms by remember { mutableStateOf(smsGranted(ctx)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasSms = smsGranted(ctx) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasSms = smsGranted(ctx)
        if (hasSms) vm.openImport()
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Card Tracker", fontWeight = FontWeight.SemiBold) },
                actions = {
                    TextButton(onClick = {
                        if (hasSms) vm.openImport() else permLauncher.launch(SMS_PERMISSIONS)
                    }) { Text("Import SMS") }
                    TextButton(onClick = { showLog = true }) { Text("SMS log") }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = {
                editingCard = null
                showCardDialog = true
            }) { Text("+ Add card") }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!hasSms) {
                item {
                    SmsBanner(
                        onEnable = { permLauncher.launch(SMS_PERMISSIONS) },
                        onSettings = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                            )
                        }
                    )
                }
            }
            item { Totals(summaries) }
            if (cards.isEmpty()) {
                item {
                    Text(
                        "No cards yet. Tap \"+ Add card\" to start. Set the \"SMS sender name\" (for example QNB) so bank messages are matched to the card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(summaries, key = { it.card.id }) { s ->
                CardItem(
                    s = s,
                    today = today,
                    purchases = purchases.filter { it.cardId == s.card.id },
                    expanded = expandedId == s.card.id,
                    onToggle = { expandedId = if (expandedId == s.card.id) null else s.card.id },
                    onAddPurchase = { purchaseTarget = s.card to null },
                    onEditPurchase = { purchaseTarget = s.card to it },
                    onEditCard = { editingCard = s.card; showCardDialog = true },
                    onPay = { vm.payStatement(s.dueItems) }
                )
            }
        }
    }

    if (showCardDialog) {
        val current = editingCard
        CardDialog(
            initial = current,
            onDismiss = { showCardDialog = false },
            onSave = { vm.saveCard(it); showCardDialog = false },
            onDelete = if (current != null) {
                { vm.deleteCard(current); showCardDialog = false }
            } else null
        )
    }
    purchaseTarget?.let { (card, p) ->
        PurchaseDialog(
            card = card,
            initial = p,
            today = today,
            onDismiss = { purchaseTarget = null },
            onSave = { vm.savePurchase(it); purchaseTarget = null },
            onDelete = if (p != null) {
                { vm.deletePurchase(p); purchaseTarget = null }
            } else null
        )
    }
    senderList?.let { list ->
        SenderPickerDialog(
            senders = list,
            cards = cards,
            onCancel = { vm.closeImport() },
            onConfirm = { mapping, days -> vm.applyMappingAndImport(mapping, days) }
        )
    }
    if (showLog) {
        SmsLogDialog(smsLog, onClear = { vm.clearSmsLog() }, onDismiss = { showLog = false })
    }
}

@Composable
fun SmsBanner(onEnable: () -> Unit, onSettings: () -> Unit) {
    M3Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Read bank SMS automatically", style = MaterialTheme.typography.titleMedium)
            Text(
                "Allow SMS access and new card purchases are added by themselves. Messages are read on this phone only.",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEnable) { Text("Allow") }
                OutlinedButton(onClick = onSettings) { Text("App settings") }
            }
            Text(
                "If Allow does nothing: App settings > three dots (top right) > Allow restricted settings, then Permissions > SMS > Allow.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Totals(list: List<CardSummary>) {
    M3Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("All cards", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth()) {
                Stat("Owed", money(list.sumOf { it.remaining }), Modifier.weight(1f))
                Stat("Available", money(list.sumOf { it.available }), Modifier.weight(1f))
            }
            Stat("Next payments total", money(list.sumOf { it.dueAmount }))
        }
    }
}

@Composable
fun CardItem(
    s: CardSummary,
    today: LocalDate,
    purchases: List<Purchase>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAddPurchase: () -> Unit,
    onEditPurchase: (Purchase) -> Unit,
    onEditCard: () -> Unit,
    onPay: () -> Unit
) {
    M3Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(s.card.label, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onEditCard) { Text("Edit") }
            }

            val used = if (s.card.creditLimit > 0) (s.remaining / s.card.creditLimit).toFloat().coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth())

            Row(Modifier.fillMaxWidth()) {
                Stat("Limit", money(s.card.creditLimit), Modifier.weight(1f))
                Stat("Owed", money(s.remaining), Modifier.weight(1f))
                Stat("Available", money(s.available), Modifier.weight(1f))
            }

            if (s.dueDate != null) {
                val days = ChronoUnit.DAYS.between(today, s.dueDate)
                val color = if (s.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                Column {
                    Text("Due ${money(s.dueAmount)} by ${s.dueDate}", color = color, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (s.overdue) "Overdue by ${-days} days" else if (days == 0L) "Due today" else "$days days left",
                        color = color, style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Text("Nothing due", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onAddPurchase) { Text("+ Purchase") }
                if (s.dueItems.isNotEmpty()) {
                    OutlinedButton(onClick = onPay) { Text("Mark paid") }
                }
                TextButton(onClick = onToggle) { Text(if (expanded) "Hide" else "Purchases (${purchases.size})") }
            }

            if (expanded) {
                if (purchases.isEmpty()) Text("No purchases yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                purchases.forEach { p ->
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { onEditPurchase(p) }.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.description.ifBlank { "No description" })
                            Text(
                                buildString {
                                    append(p.purchaseDate)
                                    if (p.settlementDate != null) append(" • settles ${p.settlementDate}")
                                    if (p.months > 1) append(" • ${p.paidInstallments}/${p.months} paid")
                                    if (p.smsKey != null) append(" • SMS")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (p.delayReason != null) {
                                Text("Delay: ${p.delayReason}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(money(p.amount), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------- Dialogs ----------

@Composable
fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun CardDialog(
    initial: Card?,
    onDismiss: () -> Unit,
    onSave: (Card) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var sender by remember { mutableStateOf(initial?.smsSender ?: "") }
    var startDay by remember { mutableStateOf(initial?.cycleStartDay?.toString() ?: "") }
    var payDay by remember { mutableStateOf(initial?.lastPayDay?.toString() ?: "") }
    var limit by remember { mutableStateOf(initial?.creditLimit?.toString() ?: "") }
    var error by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New card" else "Edit card") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("Name (e.g. QNB)", name) { name = it }
                Field("Last 4 digits (optional)", last4, KeyboardType.Number) { last4 = it.take(4) }
                Field("SMS senders (set by Import SMS, comma separated)", sender) { sender = it }
                Field("Statement start day (e.g. 1 or 16)", startDay, KeyboardType.Number) { startDay = it }
                Field("Last payment day (e.g. 26 or 1)", payDay, KeyboardType.Number) { payDay = it }
                Field("Credit limit", limit, KeyboardType.Decimal) { limit = it }
                if (error) Text("Please check the values", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete card and its purchases", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val s = startDay.toIntOrNull()
                val p = payDay.toIntOrNull()
                val l = limit.toDoubleOrNull()
                if (name.isBlank() || s == null || p == null || l == null || s !in 1..31 || p !in 1..31) {
                    error = true
                } else {
                    onSave(
                        Card(
                            id = initial?.id ?: 0,
                            name = name.trim(),
                            last4 = last4.ifBlank { null },
                            smsSender = sender.trim().ifBlank { null },
                            cycleStartDay = s,
                            lastPayDay = p,
                            creditLimit = l
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

@Composable
fun PurchaseDialog(
    card: Card,
    initial: Purchase?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (Purchase) -> Unit,
    onDelete: (() -> Unit)?
) {
    var amount by remember { mutableStateOf(initial?.amount?.toString() ?: "") }
    var purchaseDate by remember { mutableStateOf(initial?.purchaseDate ?: today.toString()) }
    var settlement by remember { mutableStateOf(initial?.settlementDate ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var months by remember { mutableStateOf((initial?.months ?: 1).toString()) }
    var paid by remember { mutableStateOf((initial?.paidInstallments ?: 0).toString()) }
    var reason by remember { mutableStateOf(initial?.delayReason ?: "") }
    var error by remember { mutableStateOf(false) }

    val amountV = amount.toDoubleOrNull()
    val monthsV = months.toIntOrNull()
    val effective = parseDate(settlement.ifBlank { purchaseDate })

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New purchase - ${card.label}" else "Edit purchase") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                Field("Purchase date (yyyy-MM-dd)", purchaseDate) { purchaseDate = it }
                Field("Settlement date (empty = same as purchase)", settlement) { settlement = it }
                Field("Delay reason (optional)", reason) { reason = it }
                Field("Description", description) { description = it }
                Field("Installment months (1 = normal)", months, KeyboardType.Number) { months = it }
                Field("Installments paid", paid, KeyboardType.Number) { paid = it }

                if (effective != null) Text("First payment: ${Calculator.firstPayDate(card, effective)}")
                if (amountV != null && monthsV != null && monthsV > 1) {
                    Text("Monthly installment: ${money(amountV / monthsV)}")
                }
                if (error) Text("Please check the values", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete purchase", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = months.toIntOrNull()
                val pd = paid.toIntOrNull()
                val ok = amountV != null && amountV > 0 &&
                    m != null && m >= 1 &&
                    pd != null && pd in 0..m &&
                    parseDate(purchaseDate) != null &&
                    (settlement.isBlank() || parseDate(settlement) != null)
                if (!ok) {
                    error = true
                } else {
                    onSave(
                        Purchase(
                            id = initial?.id ?: 0,
                            cardId = card.id,
                            amount = amountV!!,
                            purchaseDate = purchaseDate.trim(),
                            settlementDate = settlement.trim().ifBlank { null },
                            description = description.trim(),
                            months = m!!,
                            paidInstallments = pd!!,
                            delayReason = reason.trim().ifBlank { null },
                            smsKey = initial?.smsKey
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SmsLogDialog(log: List<SmsLog>, onClear: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SMS log") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (log.isEmpty()) {
                    item {
                        Text("Nothing yet. Only messages from a card's SMS sender name appear here.")
                    }
                }
                items(log) { l ->
                    Column {
                        val d = Instant.ofEpochMilli(l.receivedAt).atZone(ZoneId.systemDefault()).toLocalDateTime()
                        Text(
                            "${l.status} • ${l.sender} • ${d.toLocalDate()} ${d.toLocalTime().withNano(0)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(l.body, style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(Modifier.padding(top = 6.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onClear) { Text("Clear log") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SenderPickerDialog(
    senders: List<SenderInfo>,
    cards: List<Card>,
    onCancel: () -> Unit,
    onConfirm: (Map<String, Int?>, Int) -> Unit
) {
    // sender -> chosen card id (prefilled from what the cards already have)
    val mapping = remember {
        mutableStateMapOf<String, Int?>().apply {
            senders.forEach { s -> put(s.address, SmsImporter.matchCards(cards, s.address).firstOrNull()?.id) }
        }
    }
    var filter by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(30) }
    val shown = senders.filter {
        filter.isBlank() || it.address.contains(filter, true) || it.lastBody.contains(filter, true)
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Pick bank senders") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Choose which card each sender belongs to. Senders you leave on \"Not a card\" are ignored.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (cards.isEmpty()) {
                    Text("Add a card first, then come back here.", color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = filter, onValueChange = { filter = it },
                    label = { Text("Search sender or text") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Import last", style = MaterialTheme.typography.labelMedium)
                    listOf(30, 60, 90).forEach { d ->
                        FilterChip(selected = days == d, onClick = { days = d }, label = { Text("$d days") })
                    }
                }
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (shown.isEmpty()) item { Text("No messages found in the last 90 days.") }
                    items(shown, key = { it.address }) { s ->
                        var open by remember { mutableStateOf(false) }
                        val chosen = cards.firstOrNull { it.id == mapping[s.address] }
                        Column {
                            Text("${s.address}  (${s.count})", fontWeight = FontWeight.SemiBold)
                            Text(
                                s.lastBody.replace("\n", " ").take(110),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            androidx.compose.foundation.layout.Box {
                                OutlinedButton(onClick = { open = true }) { Text(chosen?.label ?: "Not a card") }
                                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                    DropdownMenuItem(text = { Text("Not a card") }, onClick = { mapping[s.address] = null; open = false })
                                    cards.forEach { c ->
                                        DropdownMenuItem(text = { Text(c.label) }, onClick = { mapping[s.address] = c.id; open = false })
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(mapping.toMap(), days) }) { Text("Save & import") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}
