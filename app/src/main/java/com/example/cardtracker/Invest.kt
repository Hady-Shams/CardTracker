package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.util.Locale

/** An investment account (broker, gold, certificates...). Its value is typed by the user; money in/out are Transfers with ref "I:<id>". */
@Entity(tableName = "invest_accounts")
data class InvestAccount(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val startBalance: Double,
    val color: Int,
    val sortOrder: Int,
    val archived: Boolean,
    /** Set when the account sits in the Invest trash; null for a live account. */
    val deletedAt: Long? = null
)

/** A value the user typed for an account on a date. */
@Entity(tableName = "invest_entries")
data class InvestEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val accountId: Int,
    val date: String,
    val value: Double,
    val note: String,
    /**
     * The account's net transfers on or before [date], at the moment this value was saved. The typed
     * number already includes everything moved before it, so only transfers after this snapshot are
     * added. Storing it removes the same-day ordering problem: entries and transfers carry no time.
     */
    @ColumnInfo(defaultValue = "0") val transfersAtEntry: Double = 0.0
)

@Dao
interface InvestDao {
    @Query("SELECT * FROM invest_accounts WHERE deletedAt IS NULL ORDER BY sortOrder, id") fun observeAccounts(): Flow<List<InvestAccount>>
    @Query("SELECT * FROM invest_accounts WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC, id DESC") fun observeTrash(): Flow<List<InvestAccount>>
    @Query("SELECT * FROM invest_entries ORDER BY date, id") fun observeEntries(): Flow<List<InvestEntry>>
    @Query("SELECT * FROM invest_accounts WHERE deletedAt IS NULL ORDER BY sortOrder, id") suspend fun accounts(): List<InvestAccount>
    @Query("SELECT * FROM invest_accounts ORDER BY sortOrder, id") suspend fun allAccounts(): List<InvestAccount>
    @Query("UPDATE invest_accounts SET deletedAt = :ts WHERE id = :id") suspend fun trashAccount(id: Int, ts: Long)
    @Query("UPDATE invest_accounts SET deletedAt = NULL WHERE id = :id") suspend fun restoreAccount(id: Int)
    @Query("SELECT * FROM invest_entries ORDER BY date, id") suspend fun entries(): List<InvestEntry>
    @Insert suspend fun insertAccount(a: InvestAccount): Long
    @Update suspend fun updateAccount(a: InvestAccount)
    @Delete suspend fun deleteAccount(a: InvestAccount)
    @Insert suspend fun insertEntry(e: InvestEntry)
    @Update suspend fun updateEntry(e: InvestEntry)
    @Delete suspend fun deleteEntry(e: InvestEntry)
    @Query("DELETE FROM invest_entries WHERE accountId = :id") suspend fun deleteEntriesOf(id: Int)
    @Query("DELETE FROM invest_entries") suspend fun deleteAllEntries()
    @Query("DELETE FROM invest_accounts") suspend fun deleteAllAccounts()
}

/** Names of investment accounts by ref ("I:<id>"), set by the UI so refLabel can show them. */
object InvestNames {
    @Volatile var map: Map<String, String> = emptyMap()
}

data class InvestSummary(val account: InvestAccount, val invested: Double, val value: Double, val lastValueDate: String?) {
    val change get() = value - invested
    val pct: Double? get() = if (invested > 0.0) change / invested * 100.0 else null
}

object Invest {
    fun ref(a: InvestAccount) = "I:" + a.id

    /** Money put in minus money taken out, from Transfers. */
    fun netTransfers(id: Int, transfers: List<Transfer>, after: String? = null): Double {
        val r = "I:$id"
        val l = if (after == null) transfers else transfers.filter { it.date > after }
        return l.filter { it.toRef == r }.sumOf { it.amount } - l.filter { it.fromRef == r }.sumOf { it.amount }
    }

    /**
     * invested = start + transfers in - transfers out.
     * value = the last value he typed + transfers made after that date; with no typed value, value = invested.
     */
    /** Net money moved into the account on or before [dateInclusive]: the snapshot a typed value stores. */
    fun netThrough(id: Int, transfers: List<Transfer>, dateInclusive: String): Double {
        val r = "I:$id"
        return transfers.filter { it.date <= dateInclusive && it.toRef == r }.sumOf { it.amount } -
            transfers.filter { it.date <= dateInclusive && it.fromRef == r }.sumOf { it.amount }
    }

    fun summary(a: InvestAccount, entries: List<InvestEntry>, transfers: List<Transfer>): InvestSummary {
        val invested = a.startBalance + netTransfers(a.id, transfers)
        val last = entries.filter { it.accountId == a.id }.maxWithOrNull(compareBy<InvestEntry>({ it.date }, { it.id }))
        // Only transfers after the typed value's snapshot are new money on top of it.
        val value = if (last == null) invested else last.value + (netTransfers(a.id, transfers) - last.transfersAtEntry)
        return InvestSummary(a, invested, value, last?.date)
    }

    fun pctText(p: Double?): String = if (p == null) "" else if (UiState.hideAmounts) "\u2022\u2022\u2022" else String.format(Locale.US, "%+.1f%%", p)
    fun signed(v: Double): String = if (UiState.hideAmounts) "\u2022\u2022\u2022"
        else (if (v > 0) "+" else if (v < 0) "-" else "") + money(kotlin.math.abs(v))
}

private val GAIN = Color(0xFF4CC9A0)
private val LOSS = Color(0xFFE5484D)
private fun changeColor(v: Double) = if (v < 0) LOSS else GAIN

/** The "Total wealth" header, used on the Invest segment and on Home so the two can never disagree. */
@Composable
fun TotalWealthCard(value: Double, invested: Double, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val change = value - invested
    val pct = if (invested > 0.0) change / invested * 100.0 else null
    Column(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(28.dp)).padding(18.dp)
    ) {
        Text("Total wealth", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodyMedium)
        Text("EGP ${amt(value)}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "${Invest.signed(change)}  ${Invest.pctText(pct)}".trim(),
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
        )
        Text("Invested ${amt(invested)}", color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun InvestPage(
    accounts: List<InvestAccount>, entries: List<InvestEntry>, transfers: List<Transfer>,
    onSaveAccount: (InvestAccount) -> Unit, onTrashAccount: (InvestAccount) -> Unit,
    onSaveEntry: (InvestEntry) -> Unit, onDeleteEntry: (InvestEntry) -> Unit,
    onTransferIn: (InvestAccount) -> Unit, onTransferOut: (InvestAccount) -> Unit, onEditTransfer: (Transfer) -> Unit,
    toast: (String) -> Unit
) {
    var addAccount by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<Int?>(null) }
    val live = accounts.filter { !it.archived }
    val sums = live.map { Invest.summary(it, entries, transfers) }
    val totalValue = sums.sumOf { it.value }
    val totalInvested = sums.sumOf { it.invested }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TotalWealthCard(totalValue, totalInvested)
        if (sums.isEmpty()) Text("No investment accounts yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        sums.forEach { s -> InvestAccountCard(s) { openId = s.account.id } }
        // Archive and Trash live in the top bar's dots, like every other tab.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { addAccount = true }) { Text("+ Account") }
        }
    }

    if (addAccount) InvestAccountDialog(null, onDismiss = { addAccount = false }, onSave = { onSaveAccount(it); addAccount = false })
    val open = accounts.firstOrNull { it.id == openId }
    if (open != null) InvestAccountPage(
        open, entries.filter { it.accountId == open.id }, transfers, accounts,
        onClose = { openId = null }, onSaveAccount = onSaveAccount,
        onDelete = { onTrashAccount(open); openId = null },
        onSaveEntry = onSaveEntry, onDeleteEntry = onDeleteEntry,
        onTransferIn = { openId = null; onTransferIn(open) }, onTransferOut = { openId = null; onTransferOut(open) }, onEditTransfer = { openId = null; onEditTransfer(it) }
    )
}

@Composable
private fun InvestAccountCard(s: InvestSummary, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).clickable { onClick() }.padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.account.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("Invested ${amt(s.invested)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("EGP ${amt(s.value)}", fontWeight = FontWeight.Bold)
            Text("${Invest.signed(s.change)}  ${Invest.pctText(s.pct)}".trim(), color = changeColor(s.change), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun InvestAccountDialog(initial: InvestAccount?, onDismiss: () -> Unit, onSave: (InvestAccount) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var start by remember { mutableStateOf(initial?.startBalance?.let { if (it == 0.0) "" else String.format(Locale.US, "%.2f", it) } ?: "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New investment account" else "Edit account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Name", name) { name = it }
                Field("Starting amount (optional)", start, KeyboardType.Decimal) { start = it }
                Text("Money you add later comes from Transfers. You type the current value yourself.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (error) Text("Please enter a name", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) error = true
                else onSave((initial ?: InvestAccount(name = "", startBalance = 0.0, color = 0xFF5B6CFF.toInt(), sortOrder = 0, archived = false))
                    .copy(name = name.trim(), startBalance = start.replace(",", "").toDoubleOrNull() ?: 0.0))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun InvestValueDialog(initial: InvestEntry?, accountId: Int, current: Double, netNow: Double, onDismiss: () -> Unit, onSave: (InvestEntry) -> Unit, onDelete: (() -> Unit)?) {
    var value by remember { mutableStateOf(String.format(Locale.US, "%.2f", initial?.value ?: current)) }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Update value" else "Edit value") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Current value", value, KeyboardType.Decimal) { value = it }
                DateField("Date", date, false) { date = it }
                Field("Note (optional)", note) { note = it }
                if (error) Text("Please check the value and date", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = value.replace(",", "").toDoubleOrNull()
                val d = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (v == null || v < 0 || d == null) error = true
                else onSave(InvestEntry(id = initial?.id ?: 0, accountId = accountId, date = d.toString(), value = v, note = note.trim(),
                    // A new value records today's transfers; editing an old one keeps its own snapshot.
                    transfersAtEntry = initial?.transfersAtEntry ?: netNow))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun InvestAccountPage(
    account: InvestAccount, entries: List<InvestEntry>, transfers: List<Transfer>, allAccounts: List<InvestAccount>,
    onClose: () -> Unit, onSaveAccount: (InvestAccount) -> Unit, onDelete: () -> Unit,
    onSaveEntry: (InvestEntry) -> Unit, onDeleteEntry: (InvestEntry) -> Unit,
    onTransferIn: () -> Unit, onTransferOut: () -> Unit, onEditTransfer: (Transfer) -> Unit
) {
    val s = Invest.summary(account, entries, transfers)
    val ref = "I:" + account.id
    var valueDialog by remember { mutableStateOf<InvestEntry?>(null) }
    var newValue by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val mine = transfers.filter { it.fromRef == ref || it.toRef == ref }
    data class Line(val date: String, val tie: Int, val title: String, val sub: String, val amount: String, val color: Color, val onClick: () -> Unit)
    val lines = (entries.map { e ->
        Line(e.date, e.id, "Value set", e.note, "EGP " + amt(e.value), Color.Unspecified) { valueDialog = e }
    } + mine.map { t ->
        val inn = t.toRef == ref
        Line(t.date, 1_000_000 + t.id, if (inn) "Deposit" else "Withdrawal",
            (if (inn) "From " else "To ") + InvestNames.map[if (inn) t.fromRef else t.toRef].orEmpty().ifBlank { simpleRef(if (inn) t.fromRef else t.toRef) } + (if (t.note.isNotBlank()) " \u2022 " + t.note else ""),
            (if (inn) "+" else "-") + amt(t.amount), if (inn) GAIN else LOSS) { onEditTransfer(t) }
    }).sortedWith(compareByDescending<Line> { it.date }.thenByDescending { it.tie })

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(account.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    EyeButton()
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(28.dp)).padding(18.dp)) {
                    Text("Current value", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodyMedium)
                    Text("EGP ${amt(s.value)}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("${Invest.signed(s.change)}  ${Invest.pctText(s.pct)}".trim(), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f), fontWeight = FontWeight.SemiBold)
                    Text("Invested ${amt(s.invested)}" + (s.lastValueDate?.let { "  \u2022  value set $it" } ?: "  \u2022  no value typed yet"),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { newValue = true }, modifier = Modifier.weight(1f)) { Text("Update value", maxLines = 1, fontSize = 13.sp) }
                    OutlinedButton(onClick = onTransferIn, modifier = Modifier.weight(1f)) { Text("Transfer in", maxLines = 1, fontSize = 13.sp) }
                    OutlinedButton(onClick = onTransferOut, modifier = Modifier.weight(1f)) { Text("Transfer out", maxLines = 1, fontSize = 13.sp) }
                }
                Text("History", fontWeight = FontWeight.SemiBold)
                if (lines.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                lines.forEach { l ->
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).clickable { l.onClick() }.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(l.title, fontWeight = FontWeight.SemiBold)
                            Text(l.date + if (l.sub.isNotBlank()) " \u2022 " + l.sub else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(l.amount, fontWeight = FontWeight.Bold, color = if (l.color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else l.color)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { edit = true }) { Text("Edit") }
                    OutlinedButton(onClick = { onSaveAccount(account.copy(archived = !account.archived)); onClose() }) { Text(if (account.archived) "Unarchive" else "Archive") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    val netNow = Invest.netTransfers(account.id, transfers)
    if (newValue) InvestValueDialog(null, account.id, s.value, netNow, { newValue = false }, { onSaveEntry(it); newValue = false }, null)
    valueDialog?.let { e -> InvestValueDialog(e, account.id, e.value, netNow, { valueDialog = null }, { onSaveEntry(it); valueDialog = null }, { onDeleteEntry(e); valueDialog = null }) }
    if (edit) InvestAccountDialog(account, { edit = false }, { onSaveAccount(it); edit = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${account.name}?") },
        text = { Text("It moves to the Invest trash. You can restore it from there.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
    )
}

/**
 * The archived accounts, opened from the top bar's Archive entry. Rows open the account page, so an
 * archived account can be unarchived, edited, given a value or moved back into the live list.
 */
@Composable
fun InvestArchivePage(
    accounts: List<InvestAccount>, entries: List<InvestEntry>, transfers: List<Transfer>,
    onSaveAccount: (InvestAccount) -> Unit, onTrashAccount: (InvestAccount) -> Unit,
    onSaveEntry: (InvestEntry) -> Unit, onDeleteEntry: (InvestEntry) -> Unit,
    onTransferIn: (InvestAccount) -> Unit, onTransferOut: (InvestAccount) -> Unit, onEditTransfer: (Transfer) -> Unit,
    onBack: () -> Unit
) {
    val archived = accounts.filter { it.archived }
    var openId by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ArchiveHeader("Invest archive", onBack)
        if (archived.isEmpty()) Text("No archived accounts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        archived.forEach { a -> InvestAccountCard(Invest.summary(a, entries, transfers)) { openId = a.id } }
    }
    val open = accounts.firstOrNull { it.id == openId }
    if (open != null) InvestAccountPage(
        open, entries.filter { it.accountId == open.id }, transfers, accounts,
        onClose = { openId = null }, onSaveAccount = onSaveAccount,
        onDelete = { onTrashAccount(open); openId = null },
        onSaveEntry = onSaveEntry, onDeleteEntry = onDeleteEntry,
        onTransferIn = { openId = null; onTransferIn(open) },
        onTransferOut = { openId = null; onTransferOut(open) },
        onEditTransfer = { openId = null; onEditTransfer(it) }
    )
}

/**
 * The Invest trash. Restoring is always possible. Deleting for good is refused while the account has
 * transfers, because those transfers would be left pointing at an account that no longer exists.
 */
@Composable
fun InvestTrashPage(
    trashed: List<InvestAccount>, entries: List<InvestEntry>, transfers: List<Transfer>,
    onRestore: (InvestAccount) -> Unit, onPurge: (InvestAccount) -> Unit, onBack: () -> Unit, toast: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Invest trash", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onBack) { Text("Back") }
        }
        if (trashed.isEmpty()) Text("Nothing here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        trashed.forEach { a ->
            val used = transfers.any { it.fromRef == "I:" + a.id || it.toRef == "I:" + a.id }
            val s = Invest.summary(a, entries, transfers)
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp)) {
                Text(a.name, fontWeight = FontWeight.SemiBold)
                Text("Value " + amt(s.value) + "  \u2022  Invested " + amt(s.invested), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onRestore(a) }) { Text("Restore") }
                    TextButton(onClick = {
                        if (used) toast("This account has transfers. Restore it and archive it instead.") else onPurge(a)
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

private fun simpleRef(ref: String): String = when {
    ref == "CASH" -> "Cash"
    ref.startsWith("D:") -> "Debit"
    ref.startsWith("C:") -> "Credit"
    else -> "Outside"
}
