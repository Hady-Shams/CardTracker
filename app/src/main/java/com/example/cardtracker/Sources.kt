package com.example.cardtracker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset

// ---------- labels and lists ----------

/** The two SMS permissions the app needs, shared by the Settings rows and the SMS senders screen. */
internal val SMS_PERMISSIONS = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)

internal fun smsGranted(ctx: Context) = SMS_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
}

fun appLabel(ctx: Context, pkg: String): String = runCatching {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

/** A readable label for a rule source: an app, an SMS sender, or "Any message". */
fun sourceLabel(ctx: Context, source: String?): String = when {
    source == null -> "Any message"
    Sources.isApp(source) -> appLabel(ctx, Sources.key(source))
    else -> Sources.key(source)
}

/** Apps that can show a notification: everything with a launcher entry. */
fun installedApps(ctx: Context): List<Pair<String, String>> = runCatching {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(i, 0).mapNotNull { ri ->
        val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
        pkg to (ri.loadLabel(pm)?.toString() ?: pkg)
    }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
}.getOrDefault(emptyList())

fun appIcon(ctx: Context, pkg: String): ImageBitmap? = runCatching {
    ctx.packageManager.getApplicationIcon(pkg).toBitmap(72, 72).asImageBitmap()
}.getOrNull()

private fun cardRefLabel(cards: List<Card>, debits: List<DebitCard>, ref: String?): String {
    if (ref == null) return "Choose card"
    return when {
        ref.startsWith("C:") -> cards.firstOrNull { "C:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " " + l } ?: "") } ?: "Card removed"
        ref.startsWith("D:") -> debits.firstOrNull { "D:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " " + l } ?: "") } ?: "Card removed"
        else -> "Choose card"
    }
}

/** The "read / recorded / not understood" line, same on both source screens. */
@Composable
fun CounterTile(channel: String) {
    val ctx = LocalContext.current
    val c = Prefs.counts(ctx, channel)
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text("Since this was turned on", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${c.read} read  |  ${c.recorded} recorded  |  ${c.bad} not understood", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text("Last 7 days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Settings row that opens one of the source screens. */
@Composable
fun SourceNavRow(title: String, sub: String, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Text("\u203A", style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider()
}

/** Settings row: the notification access state. Tapping it opens the apps screen, where access is granted. */
@Composable
fun NotifAccessRow(toast: (String) -> Unit, onOpen: () -> Unit = {}) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(NotifReader.granted(ctx)) }
    var log by remember { mutableStateOf(NotifLog.all(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = NotifReader.granted(ctx)
        if (now && !granted) NotifReader.rebind(ctx)
        granted = now
        log = NotifLog.all(ctx)
    }
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Read notifications", style = MaterialTheme.typography.titleMedium)
            Text(
                "Turn bank app notifications into expenses as they arrive. Nothing is read until you allow access.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            if (granted) "Allowed" else "Not allowed",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        Text("\u203A", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
    }
    // What actually arrived, newest first, so a notification that never became an expense can be read
    // and copied. Reading this never imports anything.
    Text("Recent notifications", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
    if (log.isEmpty()) {
        Text(
            "No notifications have been seen yet. Each one from a ticked app shows here the moment it arrives, whether or not it becomes an expense.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    log.forEach { e ->
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(e.app, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                Text(
                    java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", java.util.Locale.ENGLISH)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(e.text, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                clip.setText(androidx.compose.ui.text.AnnotatedString(e.text))
                toast("Copied")
            }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Copy") }
        }
    }
    HorizontalDivider()
}

/** One row on either source screen. */
@Composable
private fun SourceRow(
    icon: ImageBitmap?,
    letter: String,
    title: String,
    sub: String,
    subColor: Boolean,
    onSubClick: () -> Unit,
    checked: Boolean,
    onCheck: (Boolean) -> Unit,
    enabled: Boolean = true,
    extra: (@Composable () -> Unit)? = null
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(34.dp))
        else Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))) {
            Text(letter.take(1).uppercase(), Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = if (subColor) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onSubClick() }
            )
        }
        Checkbox(checked = checked, onCheckedChange = onCheck, enabled = enabled)
    }
    if (extra != null && checked) extra()
    HorizontalDivider()
}

/** Small header that groups a card list by type, credit first. */
@Composable
private fun CardGroupHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 2.dp))
}

/** Pick the one card an app's notifications go to. */
@Composable
private fun CardChoiceDialog(
    cards: List<Card>,
    debits: List<DebitCard>,
    current: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Card for this app") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth().clickable { onPick(null) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = current == null, onClick = { onPick(null) })
                    Text("No card (nothing is saved)")
                }
                if (cards.isNotEmpty()) {
                    CardGroupHeader("Credit")
                    cards.forEach { c ->
                        val ref = "C:" + c.id
                        Row(Modifier.fillMaxWidth().clickable { onPick(ref) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = current == ref, onClick = { onPick(ref) })
                            Text(c.name + (c.last4?.let { l -> " " + l } ?: ""))
                        }
                    }
                }
                if (debits.isNotEmpty()) {
                    CardGroupHeader("Debit")
                    debits.forEach { d ->
                        val ref = "D:" + d.id
                        Row(Modifier.fillMaxWidth().clickable { onPick(ref) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = current == ref, onClick = { onPick(ref) })
                            Text(d.name + (d.last4?.let { l -> " " + l } ?: ""))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/** The apps to read screen: one row per app, the card it goes to, a tick, and the teach row. */
@Composable
fun AppsToReadPage(toast: (String) -> Unit, onTeach: (String) -> Unit) {
    val ctx = LocalContext.current
    var cards by remember { mutableStateOf<List<Card>>(emptyList()) }
    var debits by remember { mutableStateOf<List<DebitCard>>(emptyList()) }
    var ticked by remember { mutableStateOf(Prefs.notifOn(ctx)) }
    var mapping by remember { mutableStateOf(Prefs.notifCards(ctx)) }
    var q by remember { mutableStateOf("") }
    var cardFor by remember { mutableStateOf<String?>(null) }
    var granted by remember { mutableStateOf(NotifReader.granted(ctx)) }
    val apps = remember { installedApps(ctx) }

    LaunchedEffect(Unit) {
        val db = AppDatabase.get(ctx)
        cards = db.cardDao().all()
        debits = db.debitDao().all()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = NotifReader.granted(ctx) }

    Text("Tick the apps whose notifications should become expenses. Each app goes to one card.", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (granted) {
            Text("Notification access is allowed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { NotifReader.openAccess(ctx) }) { Text("Change") }
        } else {
            Text("Notification access is not allowed yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Button(onClick = { NotifReader.openAccess(ctx) }) { Text("Grant") }
        }
    }
    OutlinedTextField(q, { q = it }, label = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Text("${ticked.size} of ${apps.size} ticked", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

    val shown = apps.filter { q.isBlank() || it.second.contains(q, true) || it.first.contains(q, true) }
        .sortedWith(compareBy({ if (ticked.contains(it.first)) 0 else 1 }, { it.second.lowercase() }))
    Column {
        shown.take(80).forEach { pair ->
            val pkg = pair.first
            val label = pair.second
            val on = ticked.contains(pkg)
            val ref = mapping[pkg]
            val icon = remember(pkg) { appIcon(ctx, pkg) }
            SourceRow(
                icon = icon, letter = label, title = label,
                sub = cardRefLabel(cards, debits, ref), subColor = ref == null,
                onSubClick = { cardFor = pkg },
                checked = on,
                onCheck = { on2 ->
                    ticked = if (on2) ticked + pkg else ticked - pkg
                    Prefs.setNotifOn(ctx, ticked)
                    if (!on2) Prefs.clearSamples(ctx, pkg)
                },
                extra = { TextButton(onClick = { onTeach(Sources.app(pkg)) }) { Text("Teach message shape") } }
            )
        }
        if (shown.size > 80) Text("Type in the search box to find the rest.", style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(4.dp))
    CounterTile("notif")

    cardFor?.let { pkg ->
        CardChoiceDialog(cards, debits, mapping[pkg], onPick = { ref ->
            mapping = if (ref == null) mapping - pkg else mapping + (pkg to ref)
            Prefs.setNotifCards(ctx, mapping)
            cardFor = null
        }, onDismiss = { cardFor = null })
    }
}

/** The SMS senders screen: the same rows, one per sender, and the read-from-a-date action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsSendersPage(toast: (String) -> Unit, onTeach: (String) -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf<List<Card>>(emptyList()) }
    var debits by remember { mutableStateOf<List<DebitCard>>(emptyList()) }
    var senders by remember { mutableStateOf<List<SenderInfo>>(emptyList()) }
    var missing by remember { mutableStateOf(false) }
    var off by remember { mutableStateOf(Prefs.smsOff(ctx)) }
    var q by remember { mutableStateOf("") }
    var cardFor by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var fromDate by remember { mutableStateOf(LocalDate.now().minusDays(90)) }
    var note by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }
    var granted by remember { mutableStateOf(smsGranted(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = smsGranted(ctx)
        version++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = smsGranted(ctx) }

    fun reload() {
        scope.launch {
            val db = AppDatabase.get(ctx)
            cards = db.cardDao().all()
            debits = db.debitDao().all()
            senders = runCatching { SmsImporter.listSenders(ctx, 90) }.getOrElse { missing = true; emptyList() }
        }
    }
    LaunchedEffect(version) { reload() }

    fun refsOf(sender: String): Set<String> {
        val set = mutableSetOf<String>()
        SmsImporter.matchCards(cards, sender).forEach { set += "C:" + it.id }
        SmsImporter.matchDebit(debits, sender).forEach { set += "D:" + it.id }
        return set
    }

    Text("One row per bank sender. Tick the ones the app may read, and choose the card their messages belong to.", style = MaterialTheme.typography.bodySmall)
    if (!granted) {
        Text("SMS access is not allowed yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { permLauncher.launch(SMS_PERMISSIONS) }) { Text("Allow") }
            OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            }) { Text("App settings") }
        }
        Text(
            "If Allow does nothing: App settings > three dots (top right) > Allow restricted settings, then Permissions > SMS > Allow.",
            style = MaterialTheme.typography.bodySmall
        )
    } else if (missing) {
        Text("SMS could not be read. Check the permission from the phone's app settings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    OutlinedTextField(q, { q = it }, label = { Text("Search sender") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val mapped = senders.count { refsOf(it.address).isNotEmpty() }
    val onCount = senders.count { refsOf(it.address).isNotEmpty() && !off.contains(Sources.sms(it.address)) }
    val needCard = senders.size - mapped
    Text(
        "$onCount of $mapped ticked" + if (needCard > 0) "  -  $needCard need a card" else "",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val shown = senders.filter { q.isBlank() || it.address.contains(q, true) || it.lastBody.contains(q, true) }
        .sortedBy { refsOf(it.address).isEmpty() }
    Column {
        shown.forEach { s ->
            val refs = refsOf(s.address)
            val mappedHere = refs.isNotEmpty()
            val on = mappedHere && !off.contains(Sources.sms(s.address))
            val sub = when {
                refs.isEmpty() -> "No card yet, choose one to turn this sender on"
                refs.size == 1 -> "Card: " + cardRefLabel(cards, debits, refs.first())
                else -> "Cards: " + refs.map { cardRefLabel(cards, debits, it) }.joinToString(", ")
            }
            SourceRow(
                icon = null, letter = s.address, title = s.address,
                sub = sub, subColor = refs.isEmpty(),
                onSubClick = { cardFor = s.address },
                checked = on,
                enabled = mappedHere,
                onCheck = { on2 ->
                    if (mappedHere) {
                        off = if (on2) off - Sources.sms(s.address) else off + Sources.sms(s.address)
                        Prefs.setSmsOff(ctx, off)
                    }
                },
                extra = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onTeach(Sources.sms(s.address)) }) { Text("Teach message shape") }
                        TextButton(onClick = { onPick(s.address) }) { Text("Pick messages") }
                    }
                }
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    CounterTile("sms")

    OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Read messages from " + fromDate.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)))
    }
    Text("Tap to change the date. 90 days ago is pre-filled, and you can move it back as far as you like.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (reading) Text("Reading...", style = MaterialTheme.typography.bodySmall)
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = fromDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        fromDate = java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickDate = false
                    reading = true
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    if (reading) {
        LaunchedEffect(reading) {
            val days = java.time.temporal.ChronoUnit.DAYS.between(fromDate, LocalDate.now()).toInt() + 1
            val st = runCatching { SmsImporter.importInbox(ctx, days.coerceIn(1, 3650)) }.getOrNull()
            note = if (st == null) "SMS permission is missing"
            else if (st.scanned == 0) "No messages from that date."
            else st.summary()
            reading = false
            version++
        }
    }

    cardFor?.let { sender ->
        MultiCardDialog(cards, debits, refsOf(sender), onSave = { picked ->
            scope.launch {
                val db = AppDatabase.get(ctx)
                val key = sender
                db.cardDao().all().forEach { c ->
                    val kept = SmsImporter.senderList(c).filter { !it.equals(key, true) }
                    val next = if (picked.contains("C:" + c.id)) kept + key else kept
                    val value = next.joinToString(", ").ifBlank { null }
                    if (value != c.smsSender) db.cardDao().update(c.copy(smsSender = value))
                }
                db.debitDao().all().forEach { d ->
                    val kept = d.smsSender.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.equals(key, true) }
                    val next = if (picked.contains("D:" + d.id)) kept + key else kept
                    val value = next.joinToString(", ").ifBlank { null }
                    if (value != d.smsSender) db.debitDao().update(d.copy(smsSender = value))
                }
                cardFor = null
                // A sender that just got a card starts on, otherwise it would stay silently switched off.
                if (picked.isNotEmpty()) {
                    off = off - Sources.sms(sender)
                    Prefs.setSmsOff(ctx, off)
                }
                version++
            }
        }, onDismiss = { cardFor = null })
    }
}

/** Several cards can share one sender: one bank number can text about more than one card. */
@Composable
private fun MultiCardDialog(
    cards: List<Card>,
    debits: List<DebitCard>,
    current: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val picked = remember { mutableStateListOf<String>().apply { addAll(current) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cards for this sender") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Tick every card this sender's messages can be about. When a message carries the card's last 4, that decides.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().clickable { picked.clear() }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = picked.isEmpty(), onCheckedChange = { picked.clear() })
                    Text("No card (nothing is saved)")
                }
                HorizontalDivider()
                if (cards.isNotEmpty()) {
                    CardGroupHeader("Credit")
                    cards.forEach { c ->
                        val ref = "C:" + c.id
                        Row(Modifier.fillMaxWidth().clickable { if (picked.contains(ref)) picked.remove(ref) else picked.add(ref) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = picked.contains(ref), onCheckedChange = { on -> if (on) picked.add(ref) else picked.remove(ref) })
                            Text(c.name + (c.last4?.let { l -> " " + l } ?: ""))
                        }
                    }
                }
                if (debits.isNotEmpty()) {
                    CardGroupHeader("Debit")
                    debits.forEach { d ->
                        val ref = "D:" + d.id
                        Row(Modifier.fillMaxWidth().clickable { if (picked.contains(ref)) picked.remove(ref) else picked.add(ref) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = picked.contains(ref), onCheckedChange = { on -> if (on) picked.add(ref) else picked.remove(ref) })
                            Text(d.name + (d.last4?.let { l -> " " + l } ?: ""))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(picked.toSet()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
