package com.example.cardtracker

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.layout.Box
import java.time.Instant
import java.time.ZoneOffset
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.ceil
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.NavigationBarItem
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.sp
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
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

class MainActivity : ComponentActivity() {
    companion object {
        var unlocked = false
        var suppress = false
        var pendingAddExpense = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("openAddExpense", false)) pendingAddExpense = true
    }

    override fun onResume() {
        super.onResume()
        UiState.hideAmounts = Prefs.hideAmounts(this)   // the widget can change it while the app is in the background
    }

    override fun onStop() {
        super.onStop()
        if (!suppress) unlocked = false
        DueWidget.refresh(this)
    }

    /** Status and navigation bar icon colour follow the app's own dark toggle, not the system theme. */
    private fun applyBarIcons(dark: Boolean) {
        val ic = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        ic.isAppearanceLightStatusBars = !dark
        ic.isAppearanceLightNavigationBars = !dark
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        applyBarIcons(Prefs.dark(this))
        if (intent?.getBooleanExtra("openAddExpense", false) == true) pendingAddExpense = true
        UiState.hideAmounts = Prefs.hideAmounts(this)
        Reminders.schedule(this)
        setContent {
            var dark by remember { mutableStateOf(Prefs.dark(this@MainActivity)) }
            val scheme = if (dark) bentoDark else bentoLight
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) {
                    val c = LocalContext.current
                    var locked by remember { mutableStateOf(Prefs.lock(c) && !unlocked) }
                    LifecycleEventEffect(Lifecycle.Event.ON_START) {
                        if (Prefs.lock(c) && !unlocked) locked = true
                        suppress = false
                    }
                    if (locked) LockScreen(onUnlocked = { unlocked = true; locked = false })
                    else App(onLockChanged = { on -> unlocked = true; if (!on) locked = false }, onThemeChanged = { dark = it; applyBarIcons(it) })
                }
            }
        }
    }
}

fun money(x: Double): String = String.format(Locale.US, "%,.2f", x)

// ---------- Main screen ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: MainViewModel = viewModel(), onLockChanged: (Boolean) -> Unit = {}, onThemeChanged: (Boolean) -> Unit = {}) {
    val ctx = LocalContext.current
    // One-time after 9.4: move debit SMS that older versions put on credit (only when SMS are already readable).
    LaunchedEffect(Unit) {
        if (!Prefs.repairV94Done(ctx) && smsGranted(ctx)) vm.runImportRepair(auto = true)
    }
    val cards by vm.cards.collectAsState()
    val purchases by vm.purchases.collectAsState()
    val trash by vm.trash.collectAsState()
    val expenses by vm.expenses.collectAsState()
    val expenseTrash by vm.expenseTrash.collectAsState()
    val recurringList by vm.recurring.collectAsState()
    val incomeList by vm.income.collectAsState()
    val transfers by vm.transfers.collectAsState()
    val investAccounts by vm.investAccounts.collectAsState()
    val investEntries by vm.investEntries.collectAsState()
    val investTrash by vm.investTrash.collectAsState()
    var showInvestArchive by remember { mutableStateOf(false) }
    var showInvestTrash by remember { mutableStateOf(false) }
    // Trashed accounts keep their names so old transfers still read properly.
    InvestNames.map = (investAccounts + investTrash).associate { "I:" + it.id to it.name }
    var transferPresetTo by remember { mutableStateOf<String?>(null) }
    val cashStart by vm.cashStart.collectAsState()
    val spendPurchases = purchases.filter { !it.isTransfer }
    val flaggedList = purchases.filter { it.flagged }
    val flaggedExpenses = expenses.filter { it.flagged }
    val debitCards by vm.debitCards.collectAsState()
    val deposits by vm.deposits.collectAsState()
    val report by vm.report.collectAsState()
    var cardsMode by remember { mutableStateOf(0) }
    var creditSel by remember { mutableStateOf(0) }
    var debitSel by remember { mutableStateOf(0) }
    var expensePresetDebit by remember { mutableStateOf<Int?>(null) }
    var expenseLocked by remember { mutableStateOf(false) }   // Add expense pressed inside a Debit/Cash card: no card picker
    var showDebitDialog by remember { mutableStateOf(false) }
    var editingDebit by remember { mutableStateOf<DebitCard?>(null) }
    var importDebitMode by remember { mutableStateOf(false) }
    var hdrTarget by remember { mutableStateOf<String?>(null) }
    var hdrVer by remember { mutableStateOf(0) }
    fun hdrModeOf(k: String): Int { hdrVer; return Prefs.hdrMode(ctx, k) }
    fun hdrCustomOf(k: String): Int { hdrVer; return Prefs.hdrCustom(ctx, k) }
    var transferTarget by remember { mutableStateOf<Triple<Transfer?, String?, Int>?>(null) } // transfer, preset from, kind 0=normal 1=cash deposit 2=cash withdrawal
    var payTarget by remember { mutableStateOf<CardSummary?>(null) }
    var depositTarget by remember { mutableStateOf<Pair<DebitCard, DebitDeposit?>?>(null) }
    val pickData by vm.pickMessages.collectAsState()
    val scope = rememberCoroutineScope()
    val message by vm.message.collectAsState()
    val restorePreview by vm.restorePreview.collectAsState()
    val senderList by vm.senders.collectAsState()
    val today = LocalDate.now()
    val summaries = cards.map { Calculator.summarize(it, purchases, today) }

    // ----- long-press drag to reorder cards -----
    val listState = rememberLazyListState()
    val localOrder = remember { mutableStateListOf<Int>() }
    var draggingId by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    var swapPending by remember { mutableStateOf(false) }
    LaunchedEffect(cards) {
        if (draggingId == null) { localOrder.clear(); localOrder.addAll(cards.map { it.id }) }
    }
    LaunchedEffect(localOrder.joinToString()) {
        withFrameNanos { }
        withFrameNanos { }
        swapPending = false
    }
    val selCredit = summaries.getOrNull(creditSel.coerceIn(0, (summaries.size - 1).coerceAtLeast(0)))
    val ordered = localOrder.mapNotNull { id -> summaries.firstOrNull { it.card.id == id } } +
        summaries.filter { it.card.id !in localOrder }

    var showCardDialog by remember { mutableStateOf(false) }
    var editingCard by remember { mutableStateOf<Card?>(null) }
    var purchaseTarget by remember { mutableStateOf<Pair<Card, Purchase?>?>(null) }
    var showTrash by remember { mutableStateOf(false) }
    var showHomeArchive by remember { mutableStateOf(false) }
    var showAllExpenses by remember { mutableStateOf(false) }
    var settingsDeep by remember { mutableStateOf(false) }
    var showMarked by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    var showCal by remember { mutableStateOf(false) }
    var showArchive by remember { mutableStateOf(false) }
    var sortNewest by remember { mutableStateOf(Prefs.sortNewest(ctx)) }
    fun toggleSort() { sortNewest = !sortNewest; Prefs.setSortNewest(ctx, sortNewest) }
    // Credit keeps its own newest/oldest switch, oldest first, and never follows Home, Debit or Cash.
    var sortCredit by remember { mutableStateOf(Prefs.sortNewestCredit(ctx)) }
    fun toggleSortCredit() { sortCredit = !sortCredit; Prefs.setSortNewestCredit(ctx, sortCredit) }
    // One running-sum state per list, so a sum on one screen cannot carry to another.
    val sumHome = rememberSum()
    val sumCredit = rememberSum()
    val sumDebit = rememberSum()
    val sumCash = rememberSum()
    val sumHistory = rememberSum()
    var syncPrompt by remember { mutableStateOf<Pair<Expense, List<RecurringSync.Candidate>>?>(null) }
    androidx.compose.runtime.LaunchedEffect(showAllExpenses) { if (!showAllExpenses) sumHistory.clear() }
    androidx.compose.runtime.LaunchedEffect(tab, cardsMode) {
        sumHome.clear(); sumCredit.clear(); sumDebit.clear(); sumCash.clear()
        // Leaving the Invest segment closes its archive and trash views.
        showInvestArchive = false
        showInvestTrash = false
    }
    var expenseTarget by remember { mutableStateOf<Pair<Expense?, String>?>(null) }
    LaunchedEffect(Unit) {
        if (MainActivity.pendingAddExpense) {
            MainActivity.pendingAddExpense = false
            tab = 0
            expenseTarget = null to "CASH"
        }
    }
    // Back closes the page he opened (trash, archive, calendar) before it leaves the tab he is on.
    androidx.activity.compose.BackHandler(enabled = tab != 0 || showTrash || showMarked || showHomeArchive || showAllExpenses) {
        when {
            showAllExpenses -> showAllExpenses = false
            showHomeArchive -> showHomeArchive = false
            showTrash -> showTrash = false
            showArchive -> showArchive = false
            showInvestArchive -> showInvestArchive = false
            showInvestTrash -> showInvestTrash = false
            showCal -> showCal = false
            showMarked -> showMarked = false
            else -> tab = 0
        }
    }
    var budget by remember { mutableStateOf(Prefs.budget(ctx)) }
    var markColors by remember { mutableStateOf(Prefs.markColors(ctx)) }
    // The row whose mark colour is being picked, right after a swipe marked it.
    var markPaletteFor by remember { mutableStateOf<String?>(null) }
    var typeColors by remember { mutableStateOf(Prefs.typeColors(ctx)) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.exportTo(it) }
    }
    var csvMonth by remember { mutableStateOf<java.time.YearMonth?>(null) }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { vm.exportCsvTo(it, csvMonth) }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingRestore = uri
        if (uri != null) vm.inspectRestore(uri)
    }
    var hasSms by remember { mutableStateOf(smsGranted(ctx)) }
    var hasNotif by remember { mutableStateOf(NotifReader.granted(ctx)) }
    var showSmsSenders by remember { mutableStateOf(false) }
    var smsTeachScope by remember { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasSms = smsGranted(ctx)
        hasNotif = NotifReader.granted(ctx)
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.message.value = null }
    }

    // Marking a row by swiping right opens the mark colour palette straight away. Closing it keeps
    // the default red, which is what a new mark has anyway.
    fun markPurchase(p: Purchase) {
        val on = !p.flagged
        vm.savePurchases(listOf(p.copy(flagged = on)))
        if (on) markPaletteFor = "P" + p.id
    }
    fun markExpenseRow(e: Expense) {
        val on = !e.flagged
        vm.flagExpense(e)
        if (on) markPaletteFor = "E" + e.id
    }
    val lineAction: (Char, Int, String) -> Unit = { kind, id, action ->
        when (kind) {
            'E' -> expenses.firstOrNull { it.id == id }?.let { e ->
                when (action) {
                    "archive" -> vm.saveExpense(e.copy(archived = !e.archived))
                    "trash" -> vm.trashExpense(e)
                    "flag" -> markExpenseRow(e)
                }
            }
            'D' -> deposits.firstOrNull { it.id == id }?.let { d ->
                when (action) {
                    "archive" -> vm.saveDeposit(d.copy(archived = !d.archived))
                    "trash" -> vm.deleteDeposit(d)
                }
            }
            'T' -> transfers.firstOrNull { it.id == id }?.let { t ->
                when (action) {
                    "archive" -> vm.setTransferArchived(t, !t.archived)
                    "trash" -> vm.deleteTransfer(t)
                }
            }
            'P' -> purchases.firstOrNull { it.id == id }?.let { p ->
                when (action) {
                    "archive" -> vm.savePurchases(listOf(p.copy(archived = !p.archived)))
                    "trash" -> vm.trashPurchase(p)
                    "flag" -> markPurchase(p)
                }
            }
        }
    }
    val lineRank: (TxLine, Double) -> Unit = { l, r ->
        val id = l.key.drop(1).toIntOrNull()
        if (id != null) when (l.key.firstOrNull()) {
            'E' -> expenses.firstOrNull { it.id == id }?.let { vm.setExpenseRank(it, r) }
            'D' -> deposits.firstOrNull { it.id == id }?.let { vm.setDepositRank(it, r) }
            'T' -> transfers.firstOrNull { it.id == id }?.let { vm.setTransferRank(it, r) }
            'P' -> purchases.firstOrNull { it.id == id }?.let { vm.setPurchaseRank(it, r) }
        }
    }
    val groupArchiveUndo: (List<TxLine>) -> Unit = { lines ->
        scope.launch {
            val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                snackbar.showSnackbar("Month archived", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
            }
            if (r == SnackbarResult.ActionPerformed) lines.forEach { l ->
                val id = l.key.drop(1).toIntOrNull() ?: return@forEach
                when (l.key.firstOrNull()) {
                    'E' -> expenses.firstOrNull { it.id == id }?.let { vm.saveExpense(it.copy(archived = false)) }
                    'D' -> deposits.firstOrNull { it.id == id }?.let { vm.saveDeposit(it.copy(archived = false)) }
                    'T' -> transfers.firstOrNull { it.id == id }?.let { vm.setTransferArchived(it, false) }
                }
            }
        }
    }
    val archiveLines: List<TxLine> = when (cardsMode) {
        3 -> emptyList()   // investment accounts archive themselves, there is no row list here
        0 -> purchases.filter { it.archived }.map { p ->
            val c = cards.firstOrNull { it.id == p.cardId }
            TxLine(p.purchaseDate, p.description.ifBlank { "No merchant" }, amt(p.amount - p.refunded), -(p.amount - p.refunded), if (p.isTransfer) 2 else 0, true,
                key = "P" + p.id, rank = p.rank, tie = p.manualOrder * 1e-3 + p.id * 1e-7, chip = c?.name ?: "", chipColor = c?.color ?: 0,
                onArchive = { vm.savePurchases(listOf(p.copy(archived = false))) }, onTrash = { vm.trashPurchase(p) }) {
                if (p.isTransfer) transfers.firstOrNull { it.purchaseId == p.id }?.let { transferTarget = Triple(it, null, 0) } else c?.let { purchaseTarget = it to p }
            }
        }
        1 -> {
            val ls = mutableListOf<TxLine>()
            expenses.filter { it.archived && it.type == "DEBIT" }.forEach { e ->
                val c = debitCards.firstOrNull { it.id == e.debitCardId }
                ls.add(TxLine(e.date, e.merchant.ifBlank { "No merchant" }, "-" + amt(e.amount), -e.amount, 0, true,
                    key = "E" + e.id, rank = e.rank, tie = e.id * 1e-7, chip = c?.name ?: "", chipColor = c?.color ?: 0,
                    onArchive = { vm.saveExpense(e.copy(archived = false)) }, onTrash = { vm.trashExpense(e) }) { expenseTarget = e to e.type })
            }
            deposits.filter { it.archived }.forEach { d ->
                val c = debitCards.firstOrNull { it.id == d.cardId }
                ls.add(TxLine(d.date, d.label.ifBlank { "Deposit" }, "+" + amt(d.amount), d.amount, 1, true,
                    key = "D" + d.id, rank = d.rank, tie = d.id * 1e-7, chip = c?.name ?: "", chipColor = c?.color ?: 0,
                    onArchive = { vm.saveDeposit(d.copy(archived = false)) }, onTrash = { vm.deleteDeposit(d) }) { c?.let { depositTarget = it to d } })
            }
            transfers.filter { it.archived && (it.fromRef.startsWith("D:") || it.toRef.startsWith("D:")) }.forEach { t ->
                val out = t.fromRef.startsWith("D:")
                val dc = debitCards.firstOrNull { "D:" + it.id == (if (out) t.fromRef else t.toRef) }
                ls.add(TxLine(t.date, (if (out) "To " else "From ") + refLabel(if (out) t.toRef else t.fromRef, cards, debitCards),
                    (if (out) "-" else "+") + amt(t.amount), if (out) -t.amount else t.amount, 2, true,
                    key = "T" + t.id, rank = t.rank, tie = t.id * 1e-7, chip = dc?.name ?: "", chipColor = dc?.color ?: 0,
                    onArchive = { vm.setTransferArchived(t, false) }, onTrash = { vm.deleteTransfer(t) }) { transferTarget = Triple(t, null, 0) })
            }
            ls
        }
        else -> {
            val ls = mutableListOf<TxLine>()
            expenses.filter { it.archived && it.type != "DEBIT" }.forEach { e ->
                ls.add(TxLine(e.date, e.merchant.ifBlank { "No merchant" }, "-" + amt(e.amount), -e.amount, 0, true,
                    key = "E" + e.id, rank = e.rank, tie = e.id * 1e-7,
                    onArchive = { vm.saveExpense(e.copy(archived = false)) }, onTrash = { vm.trashExpense(e) }) { expenseTarget = e to e.type })
            }
            transfers.filter { it.archived && (it.fromRef == "CASH" || it.toRef == "CASH") }.forEach { t ->
                val out = t.fromRef == "CASH"
                ls.add(TxLine(t.date, (if (out) "To " else "From ") + refLabel(if (out) t.toRef else t.fromRef, cards, debitCards),
                    (if (out) "-" else "+") + amt(t.amount), if (out) -t.amount else t.amount, 2, true,
                    key = "T" + t.id, rank = t.rank, tie = t.id * 1e-7,
                    onArchive = { vm.setTransferArchived(t, false) }, onTrash = { vm.deleteTransfer(t) }) { transferTarget = Triple(t, null, 0) })
            }
            ls
        }
    }
    val archiveCount = archiveLines.size

    /** "12 Dec" from a stored date. */
    fun dayLabel(d: String): String = runCatching {
        java.time.LocalDate.parse(d).let {
            "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }}"
        }
    }.getOrDefault(d)

    // Everything archived, all three types in one list, for the Home page.
    val archivedRows: List<ArchRow> = mutableListOf<ArchRow>().also { out ->
        purchases.filter { it.archived }.forEach { p ->
            val c = cards.firstOrNull { it.id == p.cardId }
            val amount = p.amount - p.refunded
            out.add(ArchRow(
                key = "P" + p.id, type = "CREDIT", date = p.purchaseDate,
                title = p.description.ifBlank { "No merchant" },
                detail = "EGP " + amt(amount) + " \u2022 " + dayLabel(p.purchaseDate) + " \u2022 Credit" + (c?.name?.let { " \u2022 " + it } ?: ""),
                amountText = amt(amount),
                onUnarchive = { vm.savePurchases(listOf(p.copy(archived = false))) },
                onOpen = {
                    if (p.isTransfer) transfers.firstOrNull { it.purchaseId == p.id }?.let { transferTarget = Triple(it, null, 0) }
                    else c?.let { purchaseTarget = it to p }
                }
            ))
        }
        expenses.filter { it.archived }.forEach { e ->
            val isDebit = e.type == "DEBIT"
            val dc = debitCards.firstOrNull { it.id == e.debitCardId }
            out.add(ArchRow(
                key = "E" + e.id, type = if (isDebit) "DEBIT" else "CASH", date = e.date,
                title = e.merchant.ifBlank { "No merchant" },
                detail = "EGP " + amt(e.amount) + " \u2022 " + dayLabel(e.date) + " \u2022 " + (if (isDebit) "Debit" else "Cash") + (dc?.name?.let { " \u2022 " + it } ?: ""),
                amountText = amt(e.amount),
                onUnarchive = { vm.saveExpense(e.copy(archived = false)) },
                onOpen = { expenseTarget = e to e.type }
            ))
        }
        deposits.filter { it.archived }.forEach { d ->
            val dc = debitCards.firstOrNull { it.id == d.cardId }
            out.add(ArchRow(
                key = "D" + d.id, type = "DEBIT", date = d.date,
                title = d.label.ifBlank { "Deposit" },
                detail = "EGP " + amt(d.amount) + " \u2022 " + dayLabel(d.date) + " \u2022 Debit" + (dc?.name?.let { " \u2022 " + it } ?: ""),
                amountText = amt(d.amount),
                onUnarchive = { vm.saveDeposit(d.copy(archived = false)) },
                onOpen = { dc?.let { depositTarget = it to d } }
            ))
        }
        // A credit transfer already appears as its purchase row, so it is skipped here.
        transfers.filter { t -> t.archived && purchases.none { p -> p.archived && t.purchaseId == p.id } }.forEach { t ->
            val isDebit = t.fromRef.startsWith("D:") || t.toRef.startsWith("D:")
            val out2 = t.fromRef == "CASH" || t.fromRef.startsWith("D:")
            out.add(ArchRow(
                key = "T" + t.id, type = if (isDebit) "DEBIT" else "CASH", date = t.date,
                title = (if (out2) "To " else "From ") + refLabel(if (out2) t.toRef else t.fromRef, cards, debitCards),
                detail = "EGP " + amt(t.amount) + " \u2022 " + dayLabel(t.date) + " \u2022 " + (if (isDebit) "Debit" else "Cash"),
                amountText = amt(t.amount),
                onUnarchive = { vm.setTransferArchived(t, false) },
                onOpen = { transferTarget = Triple(t, null, 0) }
            ))
        }
    }

    // Which list is on screen decides whose running sum the bottom bar shows. The bar itself lives
    // inside the bottom bar, so it is always drawn above the page and above the navigation inset.
    val activeSum = when {
        tab == 0 -> sumHome
        tab == 1 && cardsMode == 0 -> sumCredit
        tab == 1 && cardsMode == 1 -> sumDebit
        tab == 1 && cardsMode == 2 -> sumCash
        else -> null
    }
    // Every expense and credit purchase in the database, archived ones included, newest first: the
    // History page's rows. Trash stays out: these lists already exclude rows with a deletedAt.
    val allExpenseRows = (
        purchases.map { p ->
            Tx(p.description.ifBlank { "No merchant" }, "CREDIT", p.purchaseDate, p.amount - p.refunded, p.category ?: "", p, null)
        } + expenses.map { e ->
            Tx(e.merchant.ifBlank { "No merchant" }, e.type, e.date, e.amount, e.category, null, e)
        }).sortedByDescending { it.date }
    SumBackHandler(activeSum ?: sumHome)
    Box(Modifier.fillMaxSize().imePadding()) {
    Scaffold(
        topBar = {
            if (tab == 1) TopAppBar(
                title = { Text(when (cardsMode) { 0 -> "Credit"; 1 -> "Debit"; 2 -> "Cash"; else -> "Invest" }, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 1, softWrap = false) },
                actions = {
                    var topMenu by remember { mutableStateOf(false) }
                    EyeButton()
                    if (cardsMode == 0) TextButton(onClick = { showCal = !showCal }) { Text(if (showCal) "Cards" else "Calendar", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    Box {
                        TextButton(onClick = { topMenu = true }) { Text("...", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                        DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                            if (cardsMode == 0 || cardsMode == 1) DropdownMenuItem(text = { Text("SMS senders") }, onClick = {
                                topMenu = false
                                showSmsSenders = true
                            })
                            if (cardsMode == 3) {
                                val nArch = investAccounts.count { it.archived }
                                DropdownMenuItem(text = { Text("Archive ($nArch)") }, onClick = { topMenu = false; showInvestTrash = false; showInvestArchive = true })
                                DropdownMenuItem(text = { Text("Trash" + if (investTrash.isNotEmpty()) " (${investTrash.size})" else "") }, onClick = { topMenu = false; showInvestArchive = false; showInvestTrash = true })
                            } else {
                                DropdownMenuItem(text = { Text("Archive ($archiveCount)") }, onClick = { topMenu = false; showArchive = true })
                                val segCount = when (cardsMode) {
                                    0 -> trash.size
                                    1 -> expenseTrash.count { it.type == "DEBIT" }
                                    2 -> expenseTrash.count { it.type != "DEBIT" }
                                    else -> 0
                                }
                                DropdownMenuItem(text = { Text("Trash" + if (segCount > 0) " ($segCount)" else "") }, onClick = { topMenu = false; showTrash = true })
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.padding(bottom = if (showTrash || showHomeArchive || showAllExpenses || showArchive || showCal || showInvestArchive || showInvestTrash || settingsDeep) 12.dp else 92.dp)) },
        floatingActionButton = {
            // Lift the add-card button above the running sum bar when one is showing.
            if (tab == 1 && !showCal && !showArchive && (cardsMode == 0 || cardsMode == 1)) ExtendedFloatingActionButton(modifier = Modifier.padding(bottom = if (activeSum != null && activeSum.picked.isNotEmpty()) 142.dp else 92.dp), onClick = {
                if (cardsMode == 0) { editingCard = null; showCardDialog = true }
                else { editingDebit = null; showDebitDialog = true }
            }) { Text("+ Add card") }
        }
    ) { pad ->
        if (tab != 1 || showCal || showArchive || showTrash || showHomeArchive || showAllExpenses) {
            Box(Modifier.fillMaxSize().padding(pad)) {
                // Home opens the same trash page, but titled plainly: it lists Credit, Debit and Cash together.
                when (
                    if (tab == 1) (if (showTrash) 12 else if (showArchive) 11 else 10)
                    else if (showTrash) 12
                    else if (showHomeArchive) 13
                    else if (showAllExpenses) 14
                    else tab
                ) {
                    12 -> {
                        // Inside the Wallet tab a segment shows only its own type; Home shows all three together.
                        val segTrash = if (tab == 0 || cardsMode == 0) trash else emptyList()
                        val segExpenses = when {
                            tab == 0 -> expenseTrash
                            cardsMode == 1 -> expenseTrash.filter { it.type == "DEBIT" }
                            cardsMode == 2 -> expenseTrash.filter { it.type != "DEBIT" }
                            else -> emptyList()
                        }
                        TrashPage(
                            if (tab == 0) "Trash" else when (cardsMode) { 0 -> "Credit trash"; 1 -> "Debit trash"; else -> "Cash trash" },
                            segTrash, segExpenses, cards,
                            onRestore = { vm.restorePurchase(it) },
                            onDeleteForever = { p ->
                                vm.deleteForever(p)
                                scope.launch {
                                    val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                        snackbar.showSnackbar("Deleted permanently", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                    }
                                    if (r == SnackbarResult.ActionPerformed) vm.undoLastDelete()
                                }
                            },
                            onRestoreExpense = { vm.restoreExpense(it) },
                            onDeleteExpenseForever = { e ->
                                vm.deleteExpenseForever(e)
                                scope.launch {
                                    val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                        snackbar.showSnackbar("Deleted permanently", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                    }
                                    if (r == SnackbarResult.ActionPerformed) vm.undoLastDelete()
                                }
                            },
                            onEmpty = { ps, es ->
                                vm.emptyTrashScoped(ps, es)
                                scope.launch {
                                    val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                        snackbar.showSnackbar("Trash emptied", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                    }
                                    if (r == SnackbarResult.ActionPerformed) vm.undoLastDelete()
                                }
                            },
                            onBack = { showTrash = false },
                            typeColors = typeColors,
                            onTypeColorsChanged = { typeColors = Prefs.typeColors(ctx) },
                            showTypeFilter = tab == 0
                        )
                    }
                    13 -> ArchivedPage(
                        archivedRows, typeColors,
                        onColorsChanged = { typeColors = Prefs.typeColors(ctx) },
                        onBack = { showHomeArchive = false }
                    )
                    11 -> ArchivePage(
                        when (cardsMode) { 0 -> "Credit archive"; 1 -> "Debit archive"; 2 -> "Cash archive"; else -> "Invest" },
                        archiveLines, onBack = { showArchive = false }
                    )
                    14 -> AllExpensesPage(
                        allExpenseRows, typeColors, markColors, sumHistory,
                        onMarkColorsChanged = { markColors = Prefs.markColors(ctx) },
                        onOpen = { t ->
                            val e = t.expense
                            val p = t.purchase
                            if (e != null) expenseTarget = e to e.type
                            else if (p != null) cards.firstOrNull { it.id == p.cardId }?.let { c -> purchaseTarget = c to p }
                        },
                        onFlag = { t ->
                            val e = t.expense
                            val p = t.purchase
                            if (e != null) markExpenseRow(e) else if (p != null) markPurchase(p)
                        },
                        onBack = { showAllExpenses = false }
                    )
                    0 -> ExpensesPage(
                        cards = cards, summaries = summaries, purchases = spendPurchases, allPurchases = purchases, expenses = expenses, budget = budget,
                        onAdd = { expenseTarget = null to it },
                        onEditExpense = { expenseTarget = it to it.type },
                        onEditPurchase = { c, p -> purchaseTarget = c to p },
                        onOpenCredit = { tab = 1 },
                        trashCount = trash.size + expenseTrash.size, markedCount = flaggedList.size + flaggedExpenses.size,
                        onOpenTrash = { showTrash = true }, onOpenMarked = { showMarked = true },
                        onOpenArchived = { showHomeArchive = true },
                        onOpenAllExpenses = { showAllExpenses = true },
                        archivedCount = archivedRows.size,
                        markColors = markColors,
                        typeColors = typeColors,
                        onTypeColorsChanged = { typeColors = Prefs.typeColors(ctx) },
                        onTrashPurchase = { p ->
                            vm.trashPurchase(p)
                            scope.launch {
                                val r = kotlinx.coroutines.withTimeoutOrNull(4000L) {
                                    snackbar.showSnackbar("Moved to Trash", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                }
                                if (r == SnackbarResult.ActionPerformed) vm.restorePurchase(p)
                            }
                        },
                        onFlagPurchase = { markPurchase(it) },
                        onTrashExpense = { e ->
                            vm.trashExpense(e)
                            scope.launch {
                                val r = kotlinx.coroutines.withTimeoutOrNull(4000L) {
                                    snackbar.showSnackbar("Expense moved to Trash", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                }
                                if (r == SnackbarResult.ActionPerformed) vm.restoreExpense(e)
                            }
                        },
                        onFlagExpense = { markExpenseRow(it) },
                        onSetCategory = { p, e, c, learn -> vm.setItemCategory(p, e, c, learn) },
                        onAssignMerchant = { m, c -> vm.assignMerchantCategory(m, c) },
                        onRenameCategory = { o, n -> vm.renameCategory(o, n) },
                        onRemoveCategory = { name ->
                            vm.removeCategoryTracked(name)
                            scope.launch {
                                val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                    snackbar.showSnackbar("Category removed", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                }
                                if (r == SnackbarResult.ActionPerformed) vm.undoRemoveCategory()
                            }
                        },
                        recurring = recurringList, income = incomeList,
                        onSaveIncome = { vm.saveIncome(it) }, onDeleteIncome = { vm.deleteIncome(it) },
                        sortNewest = sortNewest, onToggleSort = ::toggleSort, sum = sumHome,
                        onRankPurchase = { p, r -> vm.setPurchaseRank(p, r) }, onRankExpense = { e, r -> vm.setExpenseRank(e, r) },
                        onExportCsv = { m ->
                            csvMonth = m
                            MainActivity.suppress = true
                            csvLauncher.launch("Expenses-Tracker-sheet-$m.csv")
                        }
                    )
                    10 -> CalendarDialog(cards, purchases) {}
                    2 -> PlanPage(
                        purchases = spendPurchases, expenses = expenses, summaries = summaries, recurring = recurringList, income = incomeList,
                        onSaveRecurring = { vm.saveRecurring(it) }, onDeleteRecurring = { vm.deleteRecurring(it) },
                        onSaveIncome = { vm.saveIncome(it) }, onDeleteIncome = { vm.deleteIncome(it) },
                        onMonthlyBudgetSaved = { budget = Prefs.budget(ctx) },
                        onOrderReset = { _, undo ->
                            scope.launch {
                                val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                    snackbar.showSnackbar("Order reset", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                }
                                if (r == SnackbarResult.ActionPerformed) undo()
                            }
                        }
                    )
                    else -> SettingsDialog(
                        onClose = {},
                        onDepthChanged = { settingsDeep = it },
                        onBudgetSaved = { budget = Prefs.budget(ctx) },
                        onExport = {
                            MainActivity.suppress = true
                            exportLauncher.launch("Expenses-Tracker-backup-${LocalDate.now()}.json")
                        },
                        onRestorePicked = {
                            MainActivity.suppress = true
                            restoreLauncher.launch(arrayOf("*/*"))
                        },
                        onExportCsv = {
                            csvMonth = null
                            MainActivity.suppress = true
                            csvLauncher.launch("Expenses-Tracker-sheet.csv")
                        },
                        onLockChanged = onLockChanged,
                        onThemeChanged = onThemeChanged,
                        onRepairImport = { vm.runImportRepair() },
                        onPickSms = { vm.openPick(it) },
                        toast = { vm.message.value = it }
                    )
                }
            }
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(pad).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (ev.changes.any { it.pressed && !it.previousPressed }) snackbar.currentSnackbarData?.dismiss()
                    }
                }
            },
            // The Add card button floats 92dp up on the Credit and Debit segments, so the last row has to clear it.
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = when {
                    showInvestArchive || showInvestTrash -> 16.dp
                    cardsMode == 0 || cardsMode == 1 -> 168.dp
                    else -> 100.dp
                }
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if ((!hasSms || !hasNotif) && (cardsMode == 0 || cardsMode == 1)) {
                item(key = "srcline") {
                    Text(
                        "SMS and notification access are turned on in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            // Switching segment closes the pages that belong to the previous one, so the
            // Credit archive cannot reappear over the Invest segment.
            // The Invest archive and trash are full pages too, so the segment row is hidden there
            // the same way it is hidden on the Credit, Debit and Cash archive pages.
            if (!(cardsMode == 3 && (showInvestArchive || showInvestTrash))) item(key = "switch") {
                CardsSwitch(cardsMode) {
                    cardsMode = it
                    showArchive = false; showCal = false; showTrash = false
                    showInvestArchive = false; showInvestTrash = false
                }
            }
            if (cardsMode == 1) item(key = "debitpage") {
                DebitPage(
                    cards = debitCards, deposits = deposits, expenses = expenses, transfers = transfers, creditCards = cards,
                    selected = debitSel, onSelect = { debitSel = it },
                    onTransfer = { transferTarget = Triple(null, "D:" + it.id, 0) },
                    onEditTransfer = { transferTarget = Triple(it, null, 0) },
                    onEdit = { editingDebit = it; showDebitDialog = true },
                    onOpenExpense = { expenseTarget = it to it.type },
                    onAddExpense = { c -> expensePresetDebit = c.id; expenseLocked = true; expenseTarget = null to "DEBIT" },
                    onAddDeposit = { depositTarget = it to null },
                    onEditDeposit = { d -> debitCards.firstOrNull { it.id == d.cardId }?.let { depositTarget = it to d } },
                    sortNewest = sortNewest, onToggleSort = ::toggleSort, onLineAction = lineAction, onRank = lineRank, sum = sumDebit,
                    headerModeOf = { hdrModeOf("D:" + it) }, headerCustomOf = { hdrCustomOf("D:" + it) },
                    onHeaderColor = { hdrTarget = "D:" + it.id }, onMove = { id, d -> vm.moveDebitCard(id, d) }, onGroupArchived = groupArchiveUndo,
                    markColors = markColors
                )
            }
            if (cardsMode == 2) item(key = "cashpage") {
                CashPage(
                    expenses = expenses, transfers = transfers, start = cashStart, credits = cards, debits = debitCards,
                    onSetBalance = { v, cur -> vm.setCashBalance(v, cur) },
                    onAddExpense = { expenseLocked = true; expenseTarget = null to "CASH" },
                    onDeposit = { transferTarget = Triple(null, null, 1) },
                    onTransfer = { transferTarget = Triple(null, "CASH", 0) },
                    onOpenExpense = { expenseTarget = it to it.type },
                    onEditTransfer = { t -> transferTarget = Triple(t, null, if (t.fromRef == "EXT") 1 else if (t.toRef == "EXT") 2 else 0) },
                    sortNewest = sortNewest, onToggleSort = ::toggleSort, onLineAction = lineAction, onRank = lineRank, sum = sumCash,
                    headerMode = hdrModeOf("CASH"), headerCustom = hdrCustomOf("CASH"),
                    onHeaderColor = { hdrTarget = "CASH" }, onGroupArchived = groupArchiveUndo,
                    markColors = markColors
                )
            }
            if (cardsMode == 3 && showInvestTrash) item(key = "investtrash") {
                InvestTrashPage(
                    investTrash, investEntries, transfers,
                    onRestore = { vm.restoreInvestAccount(it) }, onPurge = { vm.purgeInvestAccount(it) },
                    onBack = { showInvestTrash = false }, toast = { vm.message.value = it }
                )
            }
            if (cardsMode == 3 && !showInvestTrash && showInvestArchive) item(key = "investarch") {
                InvestArchivePage(
                    investAccounts, investEntries, transfers,
                    onSaveAccount = { vm.saveInvestAccount(it) }, onTrashAccount = { vm.trashInvestAccount(it) },
                    onSaveEntry = { vm.saveInvestEntry(it) }, onDeleteEntry = { vm.deleteInvestEntry(it) },
                    onTransferIn = { transferPresetTo = "I:" + it.id; transferTarget = Triple(null, null, 0) },
                    onTransferOut = { transferPresetTo = null; transferTarget = Triple(null, "I:" + it.id, 0) },
                    onEditTransfer = { transferPresetTo = null; transferTarget = Triple(it, null, 0) },
                    onBack = { showInvestArchive = false }
                )
            }
            if (cardsMode == 3 && !showInvestTrash && !showInvestArchive) item(key = "investpage") {
                InvestPage(
                    investAccounts, investEntries, transfers,
                    onSaveAccount = { vm.saveInvestAccount(it) }, onTrashAccount = { vm.trashInvestAccount(it) },
                    onSaveEntry = { vm.saveInvestEntry(it) }, onDeleteEntry = { vm.deleteInvestEntry(it) },
                    onTransferIn = { transferPresetTo = "I:" + it.id; transferTarget = Triple(null, null, 0) },
                    onTransferOut = { transferPresetTo = null; transferTarget = Triple(null, "I:" + it.id, 0) },
                    onEditTransfer = { transferPresetTo = null; transferTarget = Triple(it, null, 0) },
                    toast = { vm.message.value = it }
                )
            }
            if (false && cardsMode == 0 && selCredit != null) item(key = "totals") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Owed on ${selCredit.card.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("EGP ${money(selCredit.remaining)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Available ${money(selCredit.available)} of ${money(selCredit.card.creditLimit)} limit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (cardsMode == 0) item(key = "carousel") {
                CreditCarousel(summaries, creditSel, today, { creditSel = it }, onMove = { id, d -> vm.moveCard(id, d) },
                    
                    onEdit = { s -> editingCard = s.card; showCardDialog = true },
                    onPay = { s ->
                        if (debitCards.isNotEmpty()) payTarget = s else {
                            val items0 = s.dueItems
                            val card0 = s.card
                            vm.payStatement(card0, items0)
                            scope.launch {
                                val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                    snackbar.showSnackbar("Marked paid", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                                }
                                if (r == SnackbarResult.ActionPerformed) vm.undoPay(card0, items0)
                            }
                        }
                    })
            }
            if (cardsMode == 0 && cards.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "No cards yet. Tap \"+ Add card\" to start. Set the \"SMS sender name\" (for example QNB) so bank messages are matched to the card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (cardsMode == 0 && selCredit != null) item(key = "creditactions") {
                val s = selCredit!!
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { purchaseTarget = s.card to null }, shape = RoundedCornerShape(20.dp)) { Text("+ Expense") }
                    OutlinedButton(onClick = { transferTarget = Triple(null, "C:" + s.card.id, 0) }, shape = RoundedCornerShape(20.dp)) { Text("Transfer") }
                }
            }
            if (cardsMode == 0 && selCredit != null) item(key = "credittx") {
                val s = selCredit!!
                val ci = creditSel.coerceIn(0, (summaries.size - 1).coerceAtLeast(0))
                CreditTransactionsCard(
                    s = s, today = today,
                    onFlagPurchase = { markPurchase(it) },
                    markColors = markColors,
                    onHeaderColor = { hdrTarget = "C:" + s.card.id },
                    accent = when (hdrModeOf("C:" + s.card.id)) { 1 -> null; 2 -> Color(hdrCustomOf("C:" + s.card.id)); else -> s.card.color?.let { Color(it) } ?: Color(CREDIT_GRADS[ci % CREDIT_GRADS.size]) },
                    onArchiveGroup = { ps ->
                        vm.savePurchases(ps.map { it.copy(archived = true) })
                        scope.launch {
                            val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                                snackbar.showSnackbar("Month archived", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                            }
                            if (r == SnackbarResult.ActionPerformed) vm.savePurchases(ps.map { it.copy(archived = false) })
                        }
                    }, purchases = purchases.filter { it.cardId == s.card.id },
                    onEditPurchase = { p -> if (p.isTransfer) transfers.firstOrNull { it.purchaseId == p.id }?.let { transferTarget = Triple(it, null, 0) } else purchaseTarget = s.card to p },
                    onTrashPurchase = { p ->
                        vm.trashPurchase(p)
                        scope.launch {
                            val r = kotlinx.coroutines.withTimeoutOrNull(4000L) {
                                snackbar.showSnackbar("Moved to Trash", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                            }
                            if (r == SnackbarResult.ActionPerformed) vm.restorePurchase(p)
                        }
                    },
                    onSavePurchases = { vm.savePurchases(it) },
                    onUnpay = { vm.unpayLast(s.card, purchases) },
                    onResetOwed = { vm.setOwed(s.card, null) },
                    sortNewest = sortCredit, onToggleSort = ::toggleSortCredit, sum = sumCredit
                )
            }
        }
    }
    // Switching tabs closes the trash and archive pages, so a page opened on one tab never reappears on another.
    // A page that opens over a tab covers the bar the way the Marked page does, so the bar is not drawn at all.
    val pageOpen = showTrash || showHomeArchive || showAllExpenses || showArchive || showCal ||
        showInvestArchive || showInvestTrash || settingsDeep
    if (!pageOpen) BottomBar(Modifier.align(Alignment.BottomCenter), tab, { i -> tab = i; if (i != 1) { showCal = false; showArchive = false }; showTrash = false; showHomeArchive = false; showAllExpenses = false }, activeSum)
    }

    payTarget?.let { s ->
        var amountText by remember(s.card.id) { mutableStateOf(numText(s.dueAmount)) }
        var payer by remember(s.card.id) { mutableStateOf<String>("none") }  // "none", "D:<id>", "C:<id>"
        var badAmount by remember(s.card.id) { mutableStateOf(false) }
        var pct by remember(s.card.id) { mutableStateOf("1") }
        var feeText by remember(s.card.id) { mutableStateOf("") }
        var feeEdited by remember(s.card.id) { mutableStateOf(false) }
        val otherCredit = cards.filter { it.id != s.card.id }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { payTarget = null },
            title = { Text("Mark paid - ${s.card.label}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; badAmount = false },
                        label = { Text("Amount paid (EGP)") },
                        supportingText = { Text(if (badAmount) "Enter a valid amount" else "Owed now: ${amt(s.dueAmount)}. Paying more keeps the extra as credit on this card.") },
                        isError = badAmount,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    if (s.card.prepaid > 0) Text(
                        "Lower than the statement because an earlier overpayment left ${amt(s.card.prepaid)} as credit on this card.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Pay from", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        androidx.compose.material3.FilterChip(payer == "none", { payer = "none" }, { Text("None") })
                    }
                    if (otherCredit.isNotEmpty()) {
                        Text("Credit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            otherCredit.forEach { c -> androidx.compose.material3.FilterChip(payer == "C:" + c.id, { payer = "C:" + c.id }, { Text(c.label) }) }
                        }
                    }
                    if (debitCards.isNotEmpty()) {
                        Text("Debit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            debitCards.forEach { d -> androidx.compose.material3.FilterChip(payer == "D:" + d.id, { payer = "D:" + d.id }, { Text(d.name + (d.last4?.let { " $it" } ?: "")) }) }
                        }
                    }
                    if (payer.startsWith("C:")) {
                        val amtV = amountText.replace(",", "").toDoubleOrNull()
                        val feeAuto = Math.round((amtV ?: 0.0) * (pct.toDoubleOrNull() ?: 0.0)) / 100.0
                        OutlinedTextField(
                            value = pct,
                            onValueChange = { pct = it; feeEdited = false },
                            label = { Text("Fee % (editable)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        OutlinedTextField(
                            value = if (feeEdited) feeText else numText(feeAuto),
                            onValueChange = { feeText = it; feeEdited = true },
                            label = { Text("Fee") },
                            supportingText = { Text("The fee is an expense in Fees on that card; its owed goes up by amount + fee.") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        Text("Paying from another credit card adds the amount to that card's owed. It is a transfer, not an expense.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = amountText.replace(",", "").toDoubleOrNull()
                    if (amount == null || amount < 0) { badAmount = true; return@TextButton }
                    val items = s.dueItems
                    val card0 = s.card
                    val fromDebit = if (payer.startsWith("D:")) debitCards.firstOrNull { "D:" + it.id == payer } else null
                    val fromCredit = if (payer.startsWith("C:")) cards.firstOrNull { "C:" + it.id == payer } else null
                    val fee = if (fromCredit != null) (if (feeEdited) feeText.toDoubleOrNull() ?: 0.0 else Math.round(amount * (pct.toDoubleOrNull() ?: 0.0)) / 100.0) else 0.0
                    vm.payStatement(card0, items, fromDebit, fromCredit, amount, s.dueAmount, fee)
                    payTarget = null
                    scope.launch {
                        val r = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                            snackbar.showSnackbar("Marked paid", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                        }
                        if (r == SnackbarResult.ActionPerformed) vm.undoPay(card0, items)
                    }
                }) { Text("Mark paid") }
            },
            dismissButton = { TextButton(onClick = { payTarget = null }) { Text("Cancel") } }
        )
    }
    transferTarget?.let { (t, preset, kind) ->
        val done = { transferTarget = null; transferPresetTo = null }
        if (kind == 0) TransferDialog(t, preset, cards, debitCards, invests = investAccounts, presetTo = transferPresetTo,
            cashBalance = cashBalanceOf(cashStart, expenses, transfers), onDismiss = done,
            onSave = { vm.saveTransfer(t, it); done() },
            onDelete = if (t != null) { { vm.deleteTransfer(t); done() } } else null,
            onToExpense = if (t != null && t.smsKey != null && t.toRef == "CASH") { { vm.transferToExpense(t); done() } } else null,
            onArchive = if (t != null) ({ vm.setTransferArchived(t, !t.archived); done() }) else null,
            lockFrom = t == null && preset != null)
        else CashMoveDialog(t, kind == 1, cashBalance = cashBalanceOf(cashStart, expenses, transfers), onDismiss = done, onSave = { vm.saveTransfer(t, it); done() },
            onDelete = if (t != null) { { vm.deleteTransfer(t); done() } } else null,
            onArchive = if (t != null) ({ vm.setTransferArchived(t, !t.archived); done() }) else null)
    }
    if (showDebitDialog) {
        val cur = editingDebit
        val curBal = cur?.let { debitBalance(it, deposits, expenses, transfers) }
        DebitCardDialog(cur, currentBalance = curBal,
            onSaveBalance = if (cur != null) ({ v -> vm.setDebitBalance(cur, v, curBal ?: 0.0) }) else null,
            onDismiss = { showDebitDialog = false }, onSave = { vm.saveDebitCard(it); showDebitDialog = false },
            onDelete = if (cur != null) { { vm.deleteDebitCard(cur); showDebitDialog = false } } else null)
    }
    depositTarget?.let { (c, d) ->
        DepositDialog(c, d, cashBalance = cashBalanceOf(cashStart, expenses, transfers),
            onSaveTransfer = { vm.saveTransfer(null, it); depositTarget = null },
            onDismiss = { depositTarget = null }, onSave = { vm.saveDeposit(it); depositTarget = null },
            onDelete = if (d != null) { { vm.deleteDeposit(d); depositTarget = null } } else null,
            onArchive = if (d != null) ({ vm.saveDeposit(d.copy(archived = !d.archived)); depositTarget = null }) else null)
    }
    syncPrompt?.let { (e, cands) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { syncPrompt = null },
            title = { Text("Update the recurring bill?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This expense matches ${if (cands.size == 1) "a recurring bill" else "${cands.size} recurring bills"}. Pick the one to update. If you cancel, nothing changes.",
                        style = MaterialTheme.typography.bodySmall)
                    cands.forEach { c ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.recurring.name, fontWeight = FontWeight.SemiBold)
                                Text("${c.occurrence} \u2192 ${c.newDate}  \u2022  ${amt(e.amount)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                vm.saveRecurring(c.recurring.copy(amount = e.amount, nextDate = c.newDate.toString()))
                                syncPrompt = null
                            }) { Text("Use") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { syncPrompt = null }) { Text("Cancel") } }
        )
    }
    report?.let { ImportReportDialog(it) { vm.report.value = null } }
    if (showCardDialog) {
        val current = editingCard
        CardDialog(
            initial = current,
            summary = summaries.firstOrNull { it.card.id == current?.id },
            onDismiss = { showCardDialog = false },
            onSave = { vm.saveCard(it); showCardDialog = false },
            onDelete = if (current != null) {
                { vm.deleteCard(current); showCardDialog = false }
            } else null
        )
    }
    var smsSourceText by remember { mutableStateOf<String?>(null) }
    var smsSourceLoading by remember { mutableStateOf(false) }
    LaunchedEffect(purchaseTarget?.second?.id, expenseTarget?.first?.id) {
        val key = purchaseTarget?.second?.let { if (it.smsBody == null) it.smsKey else null }
            ?: expenseTarget?.first?.let { if (it.smsBody == null) it.smsKey else null }
        smsSourceText = null
        smsSourceLoading = key != null
        if (key != null) vm.lookupSmsBody(key) { found -> smsSourceText = found; smsSourceLoading = false }
    }
    purchaseTarget?.let { (card, p) ->
        PurchaseDialog(
            card = card,
            initial = p,
            sourceText = smsSourceText,
            sourceLoading = smsSourceLoading,
            onArchive = if (p != null) ({ vm.savePurchases(listOf(p.copy(archived = !p.archived))); purchaseTarget = null }) else null,
            today = today,
            onDismiss = { purchaseTarget = null },
            onSave = { vm.savePurchase(it); purchaseTarget = null },
            onDelete = if (p != null) {
                { vm.trashPurchase(p); purchaseTarget = null }
            } else null
        )
    }
    hdrTarget?.let { key ->
        val mode = hdrModeOf(key)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { hdrTarget = null },
            title = { Text("Group header color") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Card color", 1 to "Default", 2 to "Custom color").forEach { (m, label) ->
                        Row(Modifier.fillMaxWidth().clickable { Prefs.setHdrMode(ctx, key, m); hdrVer++ }, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = mode == m, onClick = { Prefs.setHdrMode(ctx, key, m); hdrVer++ })
                            Text(label)
                        }
                    }
                    if (mode == 2) {
                        var colourOpen by remember(key) { mutableStateOf(false) }
                        ColourDot(hdrCustomOf(key)) { colourOpen = true }
                        if (colourOpen) PaletteDialog(hdrCustomOf(key), onDismiss = { colourOpen = false }) { Prefs.setHdrCustom(ctx, key, it); hdrVer++; colourOpen = false }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { hdrTarget = null }) { Text("Done") } }
        )
    }
    if (showSmsSenders) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showSmsSenders = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                FullScreen("SMS senders", { showSmsSenders = false }) {
                    SmsSendersPage({ vm.message.value = it }, { src -> smsTeachScope = src }, { vm.openPick(it) })
                }
            }
        }
    }
    smsTeachScope?.let { src ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { smsTeachScope = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                FullScreen("Message Learner", { smsTeachScope = null }) {
                    MessageLearnerPage({ vm.message.value = it }, src, true)
                }
            }
        }
    }
    pickData?.let { (sender, msgs) ->
        PickMessagesDialog(
            sender = sender,
            messages = msgs,
            cards = if (importDebitMode) emptyList() else cards,
            debitCards = if (importDebitMode) debitCards else emptyList(),
            debitMode = importDebitMode,
            onBack = { vm.closePick() },
            onImport = { card, picked -> vm.importSelected(card, picked) },
            onImportDebit = { card, picked -> vm.importSelectedDebit(card, picked) }
        )
    }
    if (pendingRestore != null) {
        val closeRestore = { pendingRestore = null; vm.clearRestorePreview() }
        when (val p = restorePreview) {
            null -> androidx.compose.material3.AlertDialog(
                onDismissRequest = closeRestore,
                title = { Text("Reading the file") },
                text = { Text("Checking that this file is an Expenses Tracker backup.") },
                confirmButton = {},
                dismissButton = { TextButton(onClick = closeRestore) { Text("Cancel") } }
            )
            is Backup.Inspect.Bad -> androidx.compose.material3.AlertDialog(
                onDismissRequest = closeRestore,
                title = { Text("Not a backup") },
                text = { Text(p.reason) },
                confirmButton = { TextButton(onClick = closeRestore) { Text("OK") } }
            )
            is Backup.Inspect.Ok -> androidx.compose.material3.AlertDialog(
                onDismissRequest = closeRestore,
                title = { Text("Restore backup?") },
                text = {
                    Text(
                        p.summary.countsText() +
                            (p.summary.version?.let { " Made by version " + it + "." } ?: "") +
                            "\n\nThis replaces ALL cards, purchases, expenses and debit cards in the app with the ones in the file."
                    )
                },
                confirmButton = { TextButton(onClick = { vm.applyRestore(p.data); pendingRestore = null }) { Text("Restore") } },
                dismissButton = { TextButton(onClick = closeRestore) { Text("Cancel") } }
            )
        }
    }
    LaunchedEffect(expenseTarget) { if (expenseTarget == null) expenseLocked = false }
    expenseTarget?.let { (e, type) ->
        ExpenseDialog(
            initial = e, defaultType = type, presetDebitId = expensePresetDebit, debitCards = debitCards, lockType = expenseLocked && e == null,
            sourceText = smsSourceText, sourceLoading = smsSourceLoading,
            onArchive = if (e != null) ({ vm.saveExpense(e.copy(archived = !e.archived)); expenseTarget = null; expensePresetDebit = null }) else null,
            onDismiss = { expenseTarget = null; expensePresetDebit = null },
            onSave = { e ->
                vm.saveExpense(e)
                if (e.id == 0) {
                    val d0 = runCatching { LocalDate.parse(e.date) }.getOrNull()
                    if (d0 != null) {
                        val cands = RecurringSync.candidates(e.merchant, d0, recurringList)
                        if (cands.isNotEmpty()) syncPrompt = e to cands
                    }
                }
                expenseTarget = null
                expensePresetDebit = null
            },
            onDelete = if (e != null) {
                {
                    vm.trashExpense(e); expenseTarget = null
                    scope.launch {
                        val r = kotlinx.coroutines.withTimeoutOrNull(4000L) {
                            snackbar.showSnackbar("Expense moved to Trash", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
                        }
                        if (r == SnackbarResult.ActionPerformed) vm.restoreExpense(e)
                    }
                }
            } else null
        )
    }
    MarkColourEditor(
        rowKey = markPaletteFor,
        colors = markColors,
        onPick = { k, c ->
            Prefs.setMarkColor(ctx, k, c)
            markColors = Prefs.markColors(ctx)
            markPaletteFor = null
        },
        onDismiss = { markPaletteFor = null }
    )
    if (showMarked) {
        MarkedPage(
            marked = flaggedList, cards = cards,
            // The item opens on top of this page, so closing it lands back here with the list where it was.
            onOpen = { c, pp -> purchaseTarget = c to pp },
            onUnmark = { vm.savePurchases(listOf(it.copy(flagged = false))) },
            onDismiss = { showMarked = false },
            markedExpenses = flaggedExpenses,
            onOpenExpense = { expenseTarget = it to it.type },
            onUnmarkExpense = { vm.flagExpense(it) },
            onColorsChanged = { markColors = Prefs.markColors(ctx) },
            typeColors = typeColors,
            onTypeColorsChanged = { typeColors = Prefs.typeColors(ctx) }
        )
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
fun CreditTransactionsCard(
    s: CardSummary,
    accent: Color?,
    onArchiveGroup: (List<Purchase>) -> Unit = {},
    onHeaderColor: () -> Unit = {},
    today: LocalDate,
    purchases: List<Purchase>,
    onEditPurchase: (Purchase) -> Unit,
    onTrashPurchase: (Purchase) -> Unit,
    onSavePurchases: (List<Purchase>) -> Unit,
    onFlagPurchase: (Purchase) -> Unit = { p -> onSavePurchases(listOf(p.copy(flagged = !p.flagged))) },
    markColors: Map<String, Int> = emptyMap(),
    onUnpay: () -> Unit,
    onResetOwed: () -> Unit,
    sortNewest: Boolean = true, onToggleSort: () -> Unit = {}, sum: SumState? = null
) {
    val acc = accent ?: MaterialTheme.colorScheme.primary
    M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var txMenu by remember { mutableStateOf(false) }
            var showMonths by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Transactions", fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onToggleSort) { Text(if (sortNewest) "Newest first \u2193" else "Oldest first \u2191", style = MaterialTheme.typography.labelMedium) }
                    Box {
                        TextButton(onClick = { txMenu = true }) { Text("...", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                    DropdownMenu(expanded = txMenu, onDismissRequest = { txMenu = false }) {
                        if (purchases.any { it.paidInstallments > 0 }) {
                            DropdownMenuItem(text = { Text("Mark unpaid") }, onClick = { txMenu = false; onUnpay() })
                        }
                        DropdownMenuItem(text = { Text("Group header color") }, onClick = { txMenu = false; onHeaderColor() })
                        DropdownMenuItem(text = { Text("Debt by month") }, onClick = { txMenu = false; showMonths = !showMonths })
                        if (s.owedOverridden) {
                            DropdownMenuItem(text = { Text("Reset owed to default (${amt(s.owedDefault)})") }, onClick = { txMenu = false; onResetOwed() })
                        }
                    }
                    }
                }
            }
            Text("Tap the name to open, the amount to sum.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.runtime.LaunchedEffect(s.card.id) { sum?.clear() }
            var txQuery by remember { mutableStateOf("") }
            OutlinedTextField(
                value = txQuery, onValueChange = { txQuery = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search this card's purchases") }
            )
            val tq = txQuery.trim().lowercase()
            val active = purchases.filter { !it.archived }.filter {
                tq.isBlank() || it.description.lowercase().contains(tq) || (it.category ?: "").lowercase().contains(tq) ||
                    money(it.amount).contains(tq) || it.amount.toString().contains(tq)
            }
            if (active.isEmpty() && purchases.none { it.archived }) Text("No purchases yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else if (active.isEmpty() && tq.isNotBlank()) Text("Nothing matches this search", color = MaterialTheme.colorScheme.onSurfaceVariant)
            // A month group whose entries are all settled moves whole into the "Paid" section at the bottom.
            val groupsAll = Calculator.groupPurchases(s.card, active)
            val paidOrdered = (if (sortNewest) groupsAll.reversed() else groupsAll).filter { it.allPaid }
            val dueOnly = groupsAll.filter { !it.allPaid }
            val groups = if (sortNewest) dueOnly.reversed() else dueOnly
            val toggled = remember { mutableStateMapOf<String, Boolean>() }
            val firstOpen = groups.firstOrNull { !it.allPaid }?.key
            val dragOrder = remember { androidx.compose.runtime.mutableStateMapOf<String, List<Int>>() }
            val draggedId = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
            val blockHeights = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
            groups.forEach { g ->
                val open = toggled[g.key] ?: (g.key == firstOpen)
                SwipeActionBox(flagged = false,
                    onArchive = { onArchiveGroup(g.entries.map { it.p }.distinct()) },
                    onTrash = null, onFlag = null,
                    onClick = { toggled[g.key] = !open }, arrangement = Arrangement.Start, header = true) {
                    Text(if (open) "\u25BE " else "\u25B8 ", color = acc)
                    Text(g.title, style = MaterialTheme.typography.titleSmall, color = acc)
                }
                val dated = if (sortNewest) g.entries.reversed() else g.entries
                val ord = dragOrder[g.key]
                val es = if (ord != null) dated.sortedWith(compareBy({ ord.indexOf(it.p.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it.k })) else dated
                val plist = es.map { it.p }.distinct()
                // One draggable block per purchase, keyed by its id, so a held block keeps its gesture while the order changes.
                if (open) plist.forEach { pu ->
                    key(pu.id) {
                        ReorderBox(
                            onStep = { d ->
                                val cur = dragOrder[g.key] ?: plist.map { it.id }
                                val i = cur.indexOf(pu.id)
                                val j = i + d
                                if (i >= 0 && j in cur.indices) {
                                    val o = cur.toMutableList()
                                    o.add(j, o.removeAt(i))
                                    dragOrder[g.key] = o
                                    draggedId[g.key] = pu.id
                                }
                            },
                            onDrop = {
                                val o = dragOrder.remove(g.key)
                                val did = draggedId.remove(g.key)
                                if (o != null && did != null) {
                                    val byId = plist.associateBy { it.id }
                                    val others = o.filter { it != did }.mapNotNull { byId[it] }
                                    val to = o.indexOf(did)
                                    val line = byId[did]
                                    if (line != null && to >= 0) {
                                        val r = rankBetween(
                                            others.getOrNull(to - 1)?.let { Calculator.pEff(it) },
                                            others.getOrNull(to)?.let { Calculator.pEff(it) },
                                            sortNewest
                                        )
                                        if (r != Calculator.pEff(line)) onSavePurchases(listOf(line.copy(rank = r)))
                                    }
                                }
                            },
                            stepPx = { dir ->
                                val cur = dragOrder[g.key] ?: plist.map { it.id }
                                val i = cur.indexOf(pu.id)
                                val nb = cur.getOrNull(i + dir)
                                (nb?.let { blockHeights[it] } ?: blockHeights[pu.id]) ?: 0f
                            }
                        ) {
                            Column(Modifier.onSizeChanged { if (it.height > 0) blockHeights[pu.id] = it.height.toFloat() }) {
                                es.filter { it.p.id == pu.id }.forEach { e ->
                                    PurchaseRow(e, onEditPurchase, onTrashPurchase,
                                        onFlag = { onFlagPurchase(e.p) },
                                        onArchive = { onSavePurchases(listOf(e.p.copy(archived = true))) }, sum = sum,
                                        markColor = Color(markColors["P" + e.p.id] ?: MARK_RED))
                                }
                            }
                        }
                    }
                }
            }
            if (paidOrdered.isNotEmpty()) {
                val paidOpen = toggled["\$paid"] ?: false
                Row(
                    Modifier.fillMaxWidth().clickable { toggled["\$paid"] = !paidOpen }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (paidOpen) "\u25BE " else "\u25B8 ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Paid" + if (paidOpen) "" else "  (${paidOrdered.size} month groups)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (paidOpen) paidOrdered.forEach { g ->
                    key("paidgroup", g.key) {
                        val gOpen = toggled["\$paid:" + g.key] ?: true
                        SwipeActionBox(flagged = false,
                            onArchive = { onArchiveGroup(g.entries.map { it.p }.distinct()) },
                            onTrash = null, onFlag = null,
                            onClick = { toggled["\$paid:" + g.key] = !gOpen }, arrangement = Arrangement.Start, header = true) {
                            Text(if (gOpen) "\u25BE " else "\u25B8 ", color = acc)
                            Text(g.title, style = MaterialTheme.typography.titleSmall, color = acc)
                        }
                        if (gOpen) {
                            val dated = if (sortNewest) g.entries.reversed() else g.entries
                            dated.forEach { e ->
                                key("paid", e.p.id, e.k) {
                                    PurchaseRow(e, onEditPurchase, onTrashPurchase,
                                        onFlag = { onFlagPurchase(e.p) },
                                        onArchive = { onSavePurchases(listOf(e.p.copy(archived = true))) }, sum = sum,
                                        markColor = Color(markColors["P" + e.p.id] ?: MARK_RED))
                                }
                            }
                        }
                    }
                }
            }
            if (showMonths) {
                var showPaid by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(checked = showPaid, onCheckedChange = { showPaid = it })
                    Text("  Show paid months", style = MaterialTheme.typography.bodyMedium)
                }
                val rows = Calculator.monthly(s.card, purchases, showPaid)
                if (rows.isEmpty()) Text("Nothing owed", color = MaterialTheme.colorScheme.onSurfaceVariant)
                rows.forEach { r ->
                    val late = !r.paid && r.date.isBefore(today)
                    val col = when {
                        r.paid -> MaterialTheme.colorScheme.onSurfaceVariant
                        late -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${r.date}" + if (r.paid) " (paid)" else if (late) " (overdue)" else "", color = col)
                        Text(amt(r.amount), color = col, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (rows.any { !it.paid }) {
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total owed", fontWeight = FontWeight.SemiBold)
                        Text(amt(rows.filter { !it.paid }.sumOf { it.amount }), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun PurchaseRow(
    e: Calculator.Entry, onEdit: (Purchase) -> Unit, onTrash: (Purchase) -> Unit,
    onFlag: () -> Unit, onArchive: () -> Unit, sum: SumState? = null, markColor: Color = FLAG_RED
) {
    val p = e.p
    run {
        Column {
            HorizontalDivider()
            SwipeActionBox(
                flagged = p.flagged,
                onArchive = onArchive, onTrash = { onTrash(p) }, onFlag = onFlag, onClick = { onEdit(p) }
            ) {
                Row(
                    Modifier.weight(1f).alpha(if (e.paid) 0.6f else 1f)
                        .background(if (p.flagged) markColor.copy(alpha = 0.14f) else Color.Transparent)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (p.flagged) {
                        Box(Modifier.width(5.dp).height(28.dp).background(markColor, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
                        androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    } else androidx.compose.foundation.layout.Spacer(Modifier.width(15.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (p.isTransfer) Text("\u2194 ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(p.description.ifBlank { "No merchant" }, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (p.refunded >= p.amount && p.amount > 0) Text("  REFUNDED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            else if (p.refunded > 0) Text("  PARTLY REFUNDED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            buildString {
                                append(p.purchaseDate)
                                if (p.settlementDate != null) append(" \u2022 settles ${p.settlementDate}")
                                if (p.months > 1) append(" \u2022 installment ${e.k + 1}/${p.months}")
                                append(if (e.paid) " \u2022 PAID" else " \u2022 unpaid")
                                if (p.months > 1) append(" \u2022 total ${amt(p.amount - p.refunded)}")
                                if (p.refunded > 0) append(" \u2022 refunded ${amt(p.refunded)}")
                                if (!p.category.isNullOrBlank()) append(" \u2022 ${p.category}")
                                if (p.smsKey != null) append(" \u2022 SMS")
                                if (p.photo != null) append(" \u2022 \uD83D\uDCF7")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (p.delayReason != null) {
                            Text("Notes: ${p.delayReason}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Column(Modifier.padding(start = 8.dp, end = 4.dp), horizontalAlignment = Alignment.End) {
                        SumAmount(amt(if (p.months > 1) e.amount else p.amount - p.refunded), "P" + p.id + ":" + e.k, sum,
                            if (p.months > 1) e.amount else p.amount - p.refunded, MaterialTheme.colorScheme.onSurface, bold = false)
                        if (p.refunded > 0 && p.months <= 1) Text(
                            "was ${amt(p.amount)}", style = MaterialTheme.typography.labelSmall,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, allowClear: Boolean, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text("Tap to pick a date") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val initial = runCatching { LocalDate.parse(value.trim()) }.getOrNull() ?: LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (allowClear) TextButton(onClick = { onChange(""); open = false }) { Text("Clear") }
                    TextButton(onClick = { open = false }) { Text("Cancel") }
                }
            }
        ) { DatePicker(state = state) }
    }
}


@Composable
fun DueDialog(card: Card, onDismiss: () -> Unit, onSave: (Card) -> Unit) {
    var payDay by remember { mutableStateOf(card.lastPayDay.toString()) }
    var override by remember { mutableStateOf(card.dueOverride ?: "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${card.label} - payment deadline") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Last payment day of the month (1-31)", payDay, KeyboardType.Number) { payDay = it }
                Text(
                    "This changes every month from now on.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DateField("Change only the next due date", override, true) { override = it }
                Text(
                    "Leave empty to keep the automatic date. It clears itself when you tap Mark paid.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (error) Text("Please check the values", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = payDay.toIntOrNull()
                val ov = override.trim()
                val ovOk = ov.isEmpty() || parseDate(ov) != null
                if (p == null || p !in 1..31 || !ovOk) error = true
                else onSave(card.copy(lastPayDay = p, dueOverride = ov.ifEmpty { null }))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}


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
    onDelete: (() -> Unit)?,
    summary: CardSummary? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var sender by remember { mutableStateOf(initial?.smsSender ?: "") }
    var startDay by remember { mutableStateOf(initial?.cycleStartDay?.toString() ?: "") }
    var payDay by remember { mutableStateOf(initial?.lastPayDay?.toString() ?: "") }
    var limit by remember { mutableStateOf(initial?.creditLimit?.let { numText(it) } ?: "") }
    var auto by remember { mutableStateOf(initial?.autoImport ?: true) }
    var cardColor by remember { mutableStateOf(initial?.color) }
    var cardColourOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var owedText by remember { mutableStateOf(summary?.let { numText(it.remaining) } ?: "") }
    var nextDue by remember { mutableStateOf(initial?.dueOverride ?: "") }
    var pointsText by remember { mutableStateOf(initial?.rewardPoints?.toString() ?: "") }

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
                if (summary != null) {
                    Field("Owed now", owedText, KeyboardType.Decimal) { owedText = it }
                    if (summary.owedOverridden) TextButton(onClick = { owedText = numText(summary.owedDefault) }) { Text("Reset to default (${amt(summary.owedDefault)})") }
                }
                Field("Reward points", pointsText, KeyboardType.Number) { pointsText = it }
                DateField("Change only the next due date", nextDue, true) { nextDue = it }
                Text("Card color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ColourDot(cardColor ?: CREDIT_GRADS[0].toInt()) { cardColourOpen = true }
                if (cardColourOpen) PaletteDialog(cardColor ?: CREDIT_GRADS[0].toInt(), onDismiss = { cardColourOpen = false }) { cardColor = it; cardColourOpen = false }
                if (cardColor != null) TextButton(onClick = { cardColor = null }) { Text("Automatic color") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Import this card's SMS automatically", Modifier.weight(1f)); androidx.compose.material3.Switch(auto, { auto = it })
                }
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
                val nd = nextDue.trim()
                val ndOk = nd.isEmpty() || parseDate(nd) != null
                val owedV = if (summary != null) owedText.replace(",", "").toDoubleOrNull() else null
                val ptsV = pointsText.trim().ifEmpty { null }?.toIntOrNull()
                val ptsOk = pointsText.isBlank() || ptsV != null
                if (name.isBlank() || s == null || p == null || l == null || s !in 1..31 || p !in 1..31 || !ndOk || !ptsOk || (summary != null && owedV == null)) {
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
                            creditLimit = l,
                            dueOverride = nd.ifEmpty { null },
                            sortOrder = initial?.sortOrder ?: 0,
                            owedOverride = when {
                                summary == null -> initial?.owedOverride
                                owedV == summary.owedDefault -> null
                                owedV != summary.remaining -> owedV
                                else -> initial?.owedOverride
                            },
                            autoImport = auto,
                            color = cardColor,
                            prepaid = initial?.prepaid ?: 0.0,
                            statementAmount = initial?.statementAmount,
                            statementMinimum = initial?.statementMinimum,
                            statementDue = initial?.statementDue,
                            statementMonth = initial?.statementMonth,
                            rewardPoints = ptsV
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
    onDelete: (() -> Unit)?,
    onArchive: (() -> Unit)? = null,
    sourceText: String? = null,
    sourceLoading: Boolean = false
) {
    var amount by remember { mutableStateOf(initial?.amount?.let { numText(it) } ?: "") }
    var purchaseDate by remember { mutableStateOf(initial?.purchaseDate ?: today.toString()) }
    var settlement by remember { mutableStateOf(initial?.settlementDate ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var months by remember { mutableStateOf((initial?.months ?: 1).toString()) }
    var paid by remember { mutableStateOf((initial?.paidInstallments ?: 0).toString()) }
    var reason by remember { mutableStateOf(initial?.delayReason ?: "") }
    var category by remember { mutableStateOf(initial?.category?.takeIf { it.isNotBlank() }) }
    var photo by remember { mutableStateOf(initial?.photo) }
    var error by remember { mutableStateOf(false) }

    val amountV = amount.toDoubleOrNull()
    val monthsV = months.toIntOrNull()
    val autoInst: Double? = if (amountV != null && monthsV != null && monthsV > 1) ceil(amountV / monthsV) else null
    var instText by remember { mutableStateOf(initial?.installmentAmount?.let { numText(it) } ?: "") }
    var refundText by remember { mutableStateOf(if ((initial?.refunded ?: 0.0) > 0) numText(initial!!.refunded) else "") }
    var instEdited by remember {
        val st = initial?.installmentAmount
        mutableStateOf(st != null && st != ceil(initial.amount / initial.months.coerceAtLeast(1)))
    }
    val instShown = if (instEdited) instText else (autoInst?.let { numText(it) } ?: "")
    val effective = parseDate(settlement.ifBlank { purchaseDate })

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New purchase - ${card.label}" else "Edit purchase") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Field("Merchant name", description) { description = it }
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                CategoryPicker(category) { category = it }
                DateField("Purchase date", purchaseDate, false) { purchaseDate = it }
                DateField("Statement date (empty = same as purchase)", settlement, true) { settlement = it }
                // Which statement this purchase pays in, and a one-tap move to the next one.
                val stmtBase = parseDate(settlement.ifBlank { purchaseDate })
                val stmtPay = stmtBase?.let { Calculator.firstPayDate(card, it) }
                val stmtNext = stmtBase?.let { Calculator.nextStatementDate(card, it).toString() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (stmtPay != null) "Falls in the " + stmtPay.format(
                            java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.ENGLISH)
                        ) + " statement" else "",
                        style = MaterialTheme.typography.bodySmall, fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                    )
                    if (stmtNext != null) TextButton(
                        onClick = { settlement = if (settlement.trim() == stmtNext) (initial?.settlementDate ?: "") else stmtNext },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) { Text("Move to next", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                }
                Field("Installment months (1 = normal)", months, KeyboardType.Number) { months = it }
                Field("Installments paid", paid, KeyboardType.Number) { paid = it }
                Field("Notes (optional)", reason) { reason = it }
                PhotoField(photo) { photo = it }

                if (effective != null) Text("First payment: ${Calculator.firstPayDate(card, effective)}")
                if (monthsV != null && monthsV > 1) {
                    Field("Monthly installment (auto, rounded up)", instShown, KeyboardType.Decimal) {
                        instText = it; instEdited = true
                    }
                    if (instEdited) TextButton(onClick = { instEdited = false }) { Text("Reset to automatic") }
                }
                if (initial != null) {
                    Field("Refunded amount (0 = none, up to the purchase amount)", refundText, KeyboardType.Decimal) { refundText = it }
                    TextButton(onClick = { amountV?.let { refundText = numText(it) } }) { Text("Full refund") }
                }
                if (error) Text("Please check the values", color = MaterialTheme.colorScheme.error)
                if (initial != null) {
                    HorizontalDivider()
                    Text("Source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when {
                        initial.smsBody != null -> Text(initial.smsBody, style = MaterialTheme.typography.bodySmall)
                        initial.smsKey != null && sourceLoading -> Text("Looking for the original SMS on the phone...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        initial.smsKey != null && sourceText != null -> Text(sourceText, style = MaterialTheme.typography.bodySmall)
                        initial.smsKey != null -> Text("Imported from SMS; the message is no longer on the phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> Text("Added manually - no source.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Move to Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (onArchive != null) {
                    TextButton(onClick = onArchive) {
                        Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val m = months.toIntOrNull()
                val pd = paid.toIntOrNull()
                val refundV = if (refundText.isBlank()) 0.0 else refundText.toDoubleOrNull()
                val ok = amountV != null && amountV > 0 &&
                    refundV != null && refundV >= 0 && refundV <= amountV &&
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
                            smsKey = initial?.smsKey,
                            refunded = refundV!!,
                            flagged = initial?.flagged ?: false,
                            category = category,
                            manualOrder = initial?.manualOrder ?: 0,
                            isTransfer = initial?.isTransfer ?: false,
                            photo = photo,
                            installmentAmount = if (m > 1) (if (instEdited) instText.toDoubleOrNull() else autoInst) else null
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun fmt2(d: Double): String = String.format(Locale.US, "%.2f", d)
private fun numText(d: Double): String = fmt2(d)


@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) onUnlocked()
    }
    fun ask() {
        val km = ctx.getSystemService(android.content.Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        @Suppress("DEPRECATION")
        val i = km.createConfirmDeviceCredentialIntent("Card Tracker", "Unlock to see your cards")
        if (i == null) onUnlocked() else launcher.launch(i)
    }
    LaunchedEffect(Unit) { ask() }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Card Tracker is locked", style = MaterialTheme.typography.titleLarge)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 16.dp))
        Button(onClick = { ask() }) { Text("Unlock") }
    }
}


/** The floating bottom bar: a rounded surface over the page, 4dp above the phone's gesture area. */
@Composable
private fun BottomBar(modifier: Modifier = Modifier, tab: Int, onSelect: (Int) -> Unit, sum: SumState? = null) {
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
    ) {
        if (sum != null && sum.picked.isNotEmpty()) SumBar(sum, Modifier.padding(bottom = 8.dp))
        Row(
            Modifier.fillMaxWidth().height(58.dp)
                .shadow(8.dp, RoundedCornerShape(29.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(29.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("Expenses" to "\uD83D\uDCB5", "Wallet" to "\uD83D\uDCB3", "Plan" to "\uD83D\uDCC5", "Settings" to "\u2699").forEachIndexed { i, (label, icon) ->
                val sel = tab == i
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier.background(if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(11.dp))
                            .padding(horizontal = 14.dp, vertical = 1.dp)
                    ) { Text(icon, fontSize = 16.sp, lineHeight = 18.sp) }
                    Spacer(Modifier.height(2.dp))
                    Text(label, fontSize = 9.sp, lineHeight = 11.sp, style = androidx.compose.ui.text.TextStyle(lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both)), maxLines = 1, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

val bentoLight = lightColorScheme(
    primary = Color(0xFFF26B3A), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0D2), onPrimaryContainer = Color(0xFF5A1F00),
    secondary = Color(0xFF5B6CFF), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1E4FF), onSecondaryContainer = Color(0xFF1D2B53),
    tertiary = Color(0xFFF7B731), onTertiary = Color(0xFF3A2800),
    tertiaryContainer = Color(0xFFFFEFC2), onTertiaryContainer = Color(0xFF4A3300),
    background = Color(0xFFFBF6EF), onBackground = Color(0xFF2E2118),
    surface = Color(0xFFFBF6EF), onSurface = Color(0xFF2E2118),
    surfaceVariant = Color(0xFFEFE5D8), onSurfaceVariant = Color(0xFF6B5A4B),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFF1E8DB), surfaceContainerLow = Color(0xFFFFFFFF),
    outline = Color(0xFFB9A996)
)

val bentoDark = darkColorScheme(
    primary = Color(0xFF6D5CFF), onPrimary = Color.White,
    primaryContainer = Color(0xFF2A2358), onPrimaryContainer = Color(0xFFDCD6FF),
    secondary = Color(0xFF00C2A8), onSecondary = Color(0xFF00332B),
    secondaryContainer = Color(0xFF0E3A33), onSecondaryContainer = Color(0xFFB9F5E9),
    tertiary = Color(0xFFFFB020), onTertiary = Color(0xFF3A2800),
    tertiaryContainer = Color(0xFF4A3A0E), onTertiaryContainer = Color(0xFFFFE9A8),
    error = Color(0xFFFF6B6B), onError = Color.White,
    errorContainer = Color(0xFF5A1E24), onErrorContainer = Color(0xFFFFD9DC),
    background = Color(0xFF0B1020), onBackground = Color(0xFFF2F4FF),
    surface = Color(0xFF0B1020), onSurface = Color(0xFFF2F4FF),
    surfaceVariant = Color(0xFF1E2A4A), onSurfaceVariant = Color(0xFF9AA7D0),
    surfaceContainer = Color(0xFF151D38), surfaceContainerHigh = Color(0xFF1A2342),
    surfaceContainerHighest = Color(0xFF232F55), surfaceContainerLow = Color(0xFF10172C),
    outline = Color(0xFF26335F), outlineVariant = Color(0xFF26335F)
)

