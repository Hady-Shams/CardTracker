package com.example.cardtracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)

    val cards: StateFlow<List<Card>> = db.cardDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val purchases: StateFlow<List<Purchase>> = db.purchaseDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = db.expenseDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenseTrash: StateFlow<List<Expense>> = db.expenseDao().observeTrash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recurring: StateFlow<List<Recurring>> = db.recurringDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val income: StateFlow<List<Income>> = db.incomeDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trash: StateFlow<List<Purchase>> = db.purchaseDao().observeTrash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val debitCards: StateFlow<List<DebitCard>> = db.debitDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deposits: StateFlow<List<DebitDeposit>> = db.debitDao().observeDeposits()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val investAccounts: StateFlow<List<InvestAccount>> = db.investDao().observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val investEntries: StateFlow<List<InvestEntry>> = db.investDao().observeEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    /** Deleted investment accounts, kept here until restored or deleted for good. */
    val investTrash: StateFlow<List<InvestAccount>> = db.investDao().observeTrash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun saveInvestAccount(a: InvestAccount) = viewModelScope.launch(Dispatchers.IO) {
        if (a.id == 0) db.investDao().insertAccount(a.copy(sortOrder = (db.investDao().accounts().maxOfOrNull { it.sortOrder } ?: -1) + 1)) else db.investDao().updateAccount(a)
    }
    /** Moves an account to the Invest trash; nothing is lost and it can be restored. */
    fun trashInvestAccount(a: InvestAccount) = viewModelScope.launch(Dispatchers.IO) {
        db.investDao().trashAccount(a.id, System.currentTimeMillis())
    }
    fun restoreInvestAccount(a: InvestAccount) = viewModelScope.launch(Dispatchers.IO) {
        db.investDao().restoreAccount(a.id)
    }
    /** Deletes for good, typed values included. Only offered for an account with no transfers. */
    fun purgeInvestAccount(a: InvestAccount) = viewModelScope.launch(Dispatchers.IO) {
        db.withTransaction { db.investDao().deleteEntriesOf(a.id); db.investDao().deleteAccount(a) }
    }
    fun saveInvestEntry(e: InvestEntry) = viewModelScope.launch(Dispatchers.IO) {
        if (e.id == 0) db.investDao().insertEntry(e) else db.investDao().updateEntry(e)
    }
    fun deleteInvestEntry(e: InvestEntry) = viewModelScope.launch(Dispatchers.IO) { db.investDao().deleteEntry(e) }

    val transfers: StateFlow<List<Transfer>> = db.transferDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cashStart = MutableStateFlow(Prefs.cashStart(app))

    /** Result of the last SMS import, shown as a report dialog. */
    val report = MutableStateFlow<ImportStats?>(null)

    fun saveDebitCard(c: DebitCard) = viewModelScope.launch {
        if (c.id == 0) {
            val next = (db.debitDao().all().maxOfOrNull { it.sortOrder } ?: -1) + 1
            db.debitDao().insert(c.copy(sortOrder = next))
        } else db.debitDao().update(c)
    }
    // ----- cash and transfers -----
    fun setCashBalance(typed: Double, current: Double) {
        val v = cashStart.value + (typed - current)
        Prefs.setCashStart(getApplication(), v); cashStart.value = v
    }

    private suspend fun dropPurchases(t: Transfer) {
        listOfNotNull(t.purchaseId, t.feePurchaseId).forEach { id ->
            db.purchaseDao().everything().firstOrNull { it.id == id }?.let { db.purchaseDao().delete(it) }
        }
    }

    private fun refName(ref: String, cards: List<Card>, debits: List<DebitCard>): String = when {
        ref == "CASH" -> "Cash"
        ref.startsWith("D:") -> debits.firstOrNull { "D:" + it.id == ref }?.let { it.name + (it.last4?.let { l -> " $l" } ?: "") } ?: "Debit"
        ref.startsWith("C:") -> cards.firstOrNull { "C:" + it.id == ref }?.label ?: "Credit"
        else -> "Outside"
    }

    /** Saves a transfer. From a credit card it also raises the owed amount (and adds the fee as an expense). */
    fun saveTransfer(old: Transfer?, t0: Transfer) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            db.withTransaction {
                if (old != null) dropPurchases(old)
                var t = t0.copy(purchaseId = null, feePurchaseId = null)
                if (t.fromRef.startsWith("C:")) {
                    val cardId = t.fromRef.removePrefix("C:").toInt()
                    val to = refName(t.toRef, db.cardDao().all(), db.debitDao().all())
                    val desc = if (t.toRef.startsWith("C:")) "Card bill - $to" else "To $to"
                    val pid = db.purchaseDao().insertIgnore(Purchase(cardId = cardId, amount = t.amount, purchaseDate = t.date, description = desc, category = "Transfer", isTransfer = true))
                    var fid: Long? = null
                    if (t.fee > 0) fid = db.purchaseDao().insertIgnore(Purchase(cardId = cardId, amount = t.fee, purchaseDate = t.date, description = "Transfer fee", category = "Fees"))
                    t = t.copy(purchaseId = pid.toInt(), feePurchaseId = fid?.toInt())
                }
                if (t.id == 0) db.transferDao().insert(t) else db.transferDao().update(t)
            }
        }
    }

    /** Archives or unarchives a transfer and its linked credit-side purchase rows. */
    fun setTransferArchived(t: Transfer, archived: Boolean) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            db.withTransaction {
                db.transferDao().update(t.copy(archived = archived))
                val all = db.purchaseDao().everything()
                listOfNotNull(t.purchaseId, t.feePurchaseId).forEach { pid ->
                    all.firstOrNull { it.id == pid }?.let { p -> db.purchaseDao().updateAll(listOf(p.copy(archived = archived))) }
                }
            }
        }
    }

    /**
     * Remembers a deleted entry so it cannot come back, from either channel: the message key it
     * came from, and the charge's own signature (amount, day, merchant, card, kind).
     */
    private suspend fun rememberDeleted(f: TxFacts, smsKey: String?) {
        val dao = db.deletedSmsDao()
        val now = System.currentTimeMillis()
        smsKey?.let { dao.add(DeletedSmsKey(it, now)) }
        dao.add(DeletedSmsKey(Dedupe.contentSig(f), now))
    }

    fun deleteTransfer(t: Transfer) = viewModelScope.launch {
        rememberDeleted(TxFacts(t.amount, t.date, t.note, t.fromRef, "TRANSFER", 'S'), t.smsKey)
        withContext(Dispatchers.IO) { db.withTransaction { dropPurchases(t); db.transferDao().delete(t) } }
    }

    /** An ATM withdrawal that should count as a normal expense instead. */
    fun transferToExpense(t: Transfer) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            db.withTransaction {
                val dc = t.fromRef.removePrefix("D:").toIntOrNull()
                db.transferDao().delete(t)
                db.expenseDao().insert(Expense(amount = t.amount, date = t.date, merchant = t.note.removePrefix("ATM ").ifBlank { "ATM" }, category = Prefs.categoryFor(getApplication(), "ATM"), type = if (dc != null) "DEBIT" else "CASH", debitCardId = dc))
            }
        }
    }

    fun saveDeposit(d: DebitDeposit) = viewModelScope.launch { if (d.id == 0) db.debitDao().insertDeposit(d) else db.debitDao().updateDeposit(d) }
    fun deleteDeposit(d: DebitDeposit) = viewModelScope.launch {
        rememberDeleted(TxFacts(d.amount, d.date, d.label, "D:" + d.cardId, "DEPOSIT", 'S'), d.smsKey)
        db.debitDao().deleteDeposit(d)
    }
    fun deleteDebitCard(c: DebitCard) = viewModelScope.launch { db.debitDao().delete(c) }

    /** Makes the card's balance equal [typed] by moving its start balance. */
    fun setDebitBalance(c: DebitCard, typed: Double, current: Double) = viewModelScope.launch {
        db.debitDao().update(c.copy(startBalance = c.startBalance + (typed - current)))
    }

    /**
     * One-time fix for pre-9.4 imports: debit SMS that landed on a credit card move to the Trash
     * (reversible) and are imported onto the debit card. Runs automatically once after the update;
     * also available from Settings. The done flag is only set when SMS were actually readable.
     */
    fun runImportRepair(auto: Boolean = false) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        try {
            val res = withContext(Dispatchers.IO) { SmsImporter.repairCreditDebit(ctx) }
            // Empty inbox means nothing to repair; only a missing permission is worth retrying next launch.
            Prefs.setRepairV94Done(ctx)
            if (res != null) {
                val (moved, imported) = res
                if (moved > 0) message.value = "Import repair: moved $moved credit purchase(s) to the Trash and imported $imported onto the debit card. Restore any from the Trash if one was right."
                else if (!auto) message.value = "Nothing to repair - no debit SMS found on your credit cards."
            } else if (!auto) message.value = "No SMS could be read. Check the SMS permission."
        } catch (e: SecurityException) {
            if (!auto) message.value = "SMS permission is missing"
        }
    }

    /** Original SMS text for a row imported before the text was stored; null when the message is gone from the phone. */
    fun lookupSmsBody(key: String, onDone: (String?) -> Unit) = viewModelScope.launch {
        val found = withContext(Dispatchers.IO) {
            runCatching { SmsImporter.findBodyByKey(getApplication(), key) }.getOrNull()
        }
        onDone(found)
    }

    fun importDebit(c: DebitCard, days: Int) = viewModelScope.launch {
        try {
            val st = withContext(Dispatchers.IO) { SmsImporter.importDebitCard(getApplication(), c, days) }
            report.value = st
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    // ----- categories -----
    fun setItemCategory(p: Purchase?, e: Expense?, cat: String, learnRule: Boolean) = viewModelScope.launch {
        if (p != null) { db.purchaseDao().update(p.copy(category = cat)); if (learnRule) learn(p.description, cat) }
        if (e != null) { db.expenseDao().update(e.copy(category = cat)); if (learnRule) learn(e.merchant, cat) }
    }

    /** Gives every item of this merchant the category and remembers the rule. */
    fun assignMerchantCategory(merchant: String, cat: String) = viewModelScope.launch {
        val key = Prefs.ruleKey(merchant)
        if (key.isEmpty()) return@launch
        val ps = db.purchaseDao().everything().filter { Prefs.ruleKey(it.description) == key }
        if (ps.isNotEmpty()) db.purchaseDao().updateAll(ps.map { it.copy(category = cat) })
        val es = db.expenseDao().all().filter { Prefs.ruleKey(it.merchant) == key }
        if (es.isNotEmpty()) db.expenseDao().updateAll(es.map { it.copy(category = cat) })
        val ctx = getApplication<Application>()
        val rules = Prefs.rules(ctx).toMutableMap()
        if (cat == "Other") rules.remove(key) else rules[key] = cat
        Prefs.setRules(ctx, rules)
    }

    fun renameCategory(old: String, new: String) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val n = new.trim()
        if (n.isEmpty() || n == old || old == "Other") return@launch
        Prefs.setCategories(ctx, Prefs.categories(ctx).map { if (it == old) n else it }.distinct())
        Prefs.setRules(ctx, Prefs.rules(ctx).mapValues { if (it.value == old) n else it.value })
        Prefs.setBudgets(ctx, Prefs.budgets(ctx).let { b -> b.entries.associate { (if (it.key == old) n else it.key) to it.value } })
        Prefs.setCatColors(ctx, Prefs.catColors(ctx).let { b -> b.entries.associate { (if (it.key == old) n else it.key) to it.value } })
        val ps = db.purchaseDao().everything().filter { it.category == old }
        if (ps.isNotEmpty()) db.purchaseDao().updateAll(ps.map { it.copy(category = n) })
        val es = db.expenseDao().all().filter { it.category == old }
        if (es.isNotEmpty()) db.expenseDao().updateAll(es.map { it.copy(category = n) })
    }

    // Snapshot of the last removed category, so its delete can be undone (items, rules, budget, color).
    private var removedCatSnapshot: Triple<String, List<Purchase>, List<Expense>>? = null
    private var removedCatRules: Map<String, String> = emptyMap()
    private var removedCatBudget: Double? = null
    private var removedCatColor: Int? = null

    fun removeCategoryTracked(name: String) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        removedCatSnapshot = Triple(name,
            db.purchaseDao().everything().filter { it.category == name },
            db.expenseDao().all().filter { it.category == name })
        removedCatRules = Prefs.rules(ctx).filterValues { it == name }
        removedCatBudget = Prefs.budgets(ctx)[name]
        removedCatColor = Prefs.catColors(ctx)[name]
        removeCategory(name)
    }

    fun undoRemoveCategory() = viewModelScope.launch {
        val snap = removedCatSnapshot ?: return@launch
        val (name, ps, es) = snap
        val ctx = getApplication<Application>()
        if (name !in Prefs.categories(ctx)) Prefs.setCategories(ctx, Prefs.categories(ctx) + name)
        if (ps.isNotEmpty()) db.purchaseDao().updateAll(ps)
        if (es.isNotEmpty()) db.expenseDao().updateAll(es)
        if (removedCatRules.isNotEmpty()) Prefs.setRules(ctx, Prefs.rules(ctx) + removedCatRules)
        removedCatBudget?.let { Prefs.setBudgets(ctx, Prefs.budgets(ctx) + (name to it)) }
        removedCatColor?.let { Prefs.setCatColors(ctx, Prefs.catColors(ctx) + (name to it)) }
        removedCatSnapshot = null
    }

    fun removeCategory(name: String) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        if (name == "Other") return@launch
        Prefs.setCategories(ctx, Prefs.categories(ctx).filter { it != name })
        Prefs.setRules(ctx, Prefs.rules(ctx).filterValues { it != name })
        val ps = db.purchaseDao().everything().filter { it.category == name }
        if (ps.isNotEmpty()) db.purchaseDao().updateAll(ps.map { it.copy(category = "Other") })
        val es = db.expenseDao().all().filter { it.category == name }
        if (es.isNotEmpty()) db.expenseDao().updateAll(es.map { it.copy(category = "Other") })
    }

    /** One-shot message shown as a snackbar. */
    val message = MutableStateFlow<String?>(null)

    /** Moves a credit card one place left (-1) or right (+1) and saves the new order. */
    fun moveCard(id: Int, dir: Int) = viewModelScope.launch {
        val l = db.cardDao().all().toMutableList()
        val i = l.indexOfFirst { it.id == id }; val j = i + dir
        if (i < 0 || j !in l.indices) return@launch
        l.add(j, l.removeAt(i))
        l.forEachIndexed { k, c -> if (c.sortOrder != k) db.cardDao().update(c.copy(sortOrder = k)) }
    }

    fun moveDebitCard(id: Int, dir: Int) = viewModelScope.launch {
        val l = db.debitDao().all().toMutableList()
        val i = l.indexOfFirst { it.id == id }; val j = i + dir
        if (i < 0 || j !in l.indices) return@launch
        l.add(j, l.removeAt(i))
        l.forEachIndexed { k, c -> if (c.sortOrder != k) db.debitDao().update(c.copy(sortOrder = k)) }
    }

    fun saveCard(card: Card) = viewModelScope.launch {
        if (card.id == 0) {
            val next = (db.cardDao().all().maxOfOrNull { it.sortOrder } ?: -1) + 1
            db.cardDao().insert(card.copy(sortOrder = next))
        } else db.cardDao().update(card)
    }

    fun saveOrder(ids: List<Int>) = viewModelScope.launch {
        val dao = db.cardDao()
        dao.all().forEach { c ->
            val pos = ids.indexOf(c.id)
            if (pos >= 0 && pos != c.sortOrder) dao.update(c.copy(sortOrder = pos))
        }
    }

    fun deleteCard(card: Card) = viewModelScope.launch {
        db.cardDao().delete(card)
    }

    fun setPurchaseRank(p: Purchase, r: Double) = viewModelScope.launch { db.purchaseDao().update(p.copy(rank = r)) }
    fun setExpenseRank(e: Expense, r: Double) = viewModelScope.launch { db.expenseDao().update(e.copy(rank = r)) }
    fun setDepositRank(d: DebitDeposit, r: Double) = viewModelScope.launch { db.debitDao().updateDeposit(d.copy(rank = r)) }
    fun setTransferRank(t: Transfer, r: Double) = viewModelScope.launch { db.transferDao().update(t.copy(rank = r)) }

    fun savePurchase(p0: Purchase) = viewModelScope.launch {
        val p = p0.copy(category = p0.category?.takeIf { it.isNotBlank() } ?: Prefs.categoryFor(getApplication(), p0.description))
        if (p.id == 0) db.purchaseDao().insert(p) else db.purchaseDao().update(p)
        learn(p.description, p.category)
    }

    fun saveExpense(e0: Expense) = viewModelScope.launch {
        val e = e0.copy(category = e0.category.ifBlank { Prefs.categoryFor(getApplication(), e0.merchant) })
        if (e.id == 0) db.expenseDao().insert(e) else db.expenseDao().update(e)
        learn(e.merchant, e.category)
    }

    fun saveRecurring(r: Recurring) = viewModelScope.launch { if (r.id == 0) db.recurringDao().insert(r) else db.recurringDao().update(r) }
    fun deleteRecurring(r: Recurring) = viewModelScope.launch { db.recurringDao().delete(r) }
    fun saveIncome(i: Income) = viewModelScope.launch { if (i.id == 0) db.incomeDao().insert(i) else db.incomeDao().update(i) }
    fun deleteIncome(i: Income) = viewModelScope.launch { db.incomeDao().delete(i) }

    /** Moves an expense to the Trash (it can be restored). */
    fun trashExpense(e: Expense) = viewModelScope.launch { db.expenseDao().update(e.copy(deletedAt = System.currentTimeMillis())) }
    fun flagExpense(e: Expense) = viewModelScope.launch { db.expenseDao().update(e.copy(flagged = !e.flagged)) }
    fun restoreExpense(e: Expense) = viewModelScope.launch { db.expenseDao().update(e.copy(deletedAt = null)) }
    fun deleteExpenseForever(e: Expense) = viewModelScope.launch {
        lastDeletedPurchases = emptyList(); lastDeletedExpenses = listOf(e)
        rememberDeleted(TxFacts(e.amount, e.date, e.merchant, e.debitCardId?.let { id -> "D:$id" }, e.type, 'S'), e.smsKey)
        db.expenseDao().delete(e)
    }

    /** Remembers merchant -> category and applies it to older items of that merchant that have no category yet. */
    private suspend fun learn(merchant: String, category: String?) {
        val key = Prefs.ruleKey(merchant)
        if (key.isEmpty() || category.isNullOrBlank()) return
        val ctx = getApplication<Application>()
        val rules = Prefs.rules(ctx).toMutableMap()
        if (category == "Other") rules.remove(key) else rules[key] = category
        Prefs.setRules(ctx, rules)
        if (category == "Other") return
        val blank = { c: String? -> c.isNullOrBlank() || c == "Other" }
        val ps = db.purchaseDao().everything().filter { Prefs.ruleKey(it.description) == key && blank(it.category) }
        if (ps.isNotEmpty()) db.purchaseDao().updateAll(ps.map { it.copy(category = category) })
        val es = db.expenseDao().all().filter { Prefs.ruleKey(it.merchant) == key && blank(it.category) }
        if (es.isNotEmpty()) db.expenseDao().updateAll(es.map { it.copy(category = category) })
    }

    /** Sets the owed amount of a card by hand; null goes back to the calculated amount. */
    fun setOwed(card: Card, value: Double?) = viewModelScope.launch {
        db.cardDao().update(card.copy(owedOverride = value))
    }

    /** Moves a purchase to the Trash (it can be restored). */
    fun trashPurchase(p: Purchase) = viewModelScope.launch {
        if (p.isTransfer) { db.transferDao().all().firstOrNull { it.purchaseId == p.id }?.let { deleteTransfer(it) }; return@launch }
        db.purchaseDao().update(p.copy(deletedAt = System.currentTimeMillis()))
    }

    fun restorePurchase(p: Purchase) = viewModelScope.launch {
        db.purchaseDao().update(p.copy(deletedAt = null))
    }

    /** Rows removed by the last destructive delete, so Undo can put them back with their own ids. */
    private var lastDeletedPurchases: List<Purchase> = emptyList()
    private var lastDeletedExpenses: List<Expense> = emptyList()

    fun deleteForever(p: Purchase) = viewModelScope.launch {
        lastDeletedPurchases = listOf(p); lastDeletedExpenses = emptyList()
        rememberDeleted(TxFacts(p.amount, p.purchaseDate, p.description, "C:" + p.cardId, "CREDIT", 'S'), p.smsKey)
        db.purchaseDao().delete(p)
    }

    /** Puts the last deleted rows back exactly as they were, ids included, and forgets their import guards. */
    fun undoLastDelete() = viewModelScope.launch {
        val ps = lastDeletedPurchases
        val es = lastDeletedExpenses
        lastDeletedPurchases = emptyList(); lastDeletedExpenses = emptyList()
        ps.forEach { p ->
            db.purchaseDao().insert(p)
            db.deletedSmsDao().remove(Dedupe.contentSig(TxFacts(p.amount, p.purchaseDate, p.description, "C:" + p.cardId, "CREDIT", 'S')))
            p.smsKey?.let { db.deletedSmsDao().remove(it) }
        }
        es.forEach { e ->
            db.expenseDao().insert(e)
            db.deletedSmsDao().remove(Dedupe.contentSig(TxFacts(e.amount, e.date, e.merchant, e.debitCardId?.let { id -> "D:$id" }, e.type, 'S')))
            e.smsKey?.let { db.deletedSmsDao().remove(it) }
        }
    }

    fun emptyTrash() = viewModelScope.launch {
        // Only entries already in the Trash disappear, so remember only those.
        val now = System.currentTimeMillis()
        val keys = mutableListOf<String>()
        db.purchaseDao().everything().filter { it.deletedAt != null }.forEach { p ->
            p.smsKey?.let { keys += it }
            keys += Dedupe.contentSig(TxFacts(p.amount, p.purchaseDate, p.description, "C:" + p.cardId, "CREDIT", 'S'))
        }
        db.expenseDao().all().filter { it.deletedAt != null }.forEach { e ->
            e.smsKey?.let { keys += it }
            keys += Dedupe.contentSig(TxFacts(e.amount, e.date, e.merchant, e.debitCardId?.let { id -> "D:$id" }, e.type, 'S'))
        }
        if (keys.isNotEmpty()) db.deletedSmsDao().addAll(keys.map { DeletedSmsKey(it, now) })
        db.purchaseDao().emptyTrash(); db.expenseDao().emptyTrash()
    }

    /** Empties only the rows the caller is showing: one segment's trash, or all three from Home. */
    fun emptyTrashScoped(purchases: List<Purchase>, expenses: List<Expense>) = viewModelScope.launch {
        lastDeletedPurchases = purchases; lastDeletedExpenses = expenses
        purchases.forEach { p ->
            rememberDeleted(TxFacts(p.amount, p.purchaseDate, p.description, "C:" + p.cardId, "CREDIT", 'S'), p.smsKey)
            db.purchaseDao().delete(p)
        }
        expenses.forEach { e ->
            rememberDeleted(TxFacts(e.amount, e.date, e.merchant, e.debitCardId?.let { id -> "D:$id" }, e.type, 'S'), e.smsKey)
            db.expenseDao().delete(e)
        }
    }

    fun savePurchases(list: List<Purchase>) = viewModelScope.launch { db.purchaseDao().updateAll(list) }

    /** Deletes the newest "Card bill" debit->credit transfer of this card, if any (reverses a Mark paid from debit). */
    private suspend fun dropBillTransfer(card: Card) {
        val bill = db.transferDao().all()
            .filter { it.toRef == "C:" + card.id && (it.fromRef.startsWith("D:") || it.fromRef.startsWith("C:")) && it.note == "Card bill" && it.smsKey == null }
            .maxByOrNull { it.id } ?: return
        // A payment made from another credit card added a transfer row on that card; remove it too.
        bill.purchaseId?.let { pid -> db.purchaseDao().everything().firstOrNull { it.id == pid }?.let { db.purchaseDao().delete(it) } }
        db.transferDao().delete(bill)
    }

    /** Puts back what Mark paid changed, including the debit deduction. */
    fun undoPay(card: Card, items: List<Purchase>) = viewModelScope.launch {
        db.purchaseDao().updateAll(items)
        db.cardDao().update(card)
        dropBillTransfer(card)
    }

    /** Reverts the most recently paid pay date of a card (Mark unpaid), including the debit deduction. */
    fun unpayLast(card: Card, purchases: List<Purchase>) = viewModelScope.launch {
        val paid = purchases.filter { it.cardId == card.id && it.paidInstallments > 0 }
        val latest = paid.maxOfOrNull { Calculator.installmentPayDate(card, it, it.paidInstallments - 1) } ?: return@launch
        val back = paid.filter { Calculator.installmentPayDate(card, it, it.paidInstallments - 1) == latest }
        db.purchaseDao().updateAll(back.map { it.copy(paidInstallments = it.paidInstallments - 1) })
        dropBillTransfer(card)
        message.value = "Marked unpaid: ${back.size} purchase(s) for $latest"
    }

    /**
     * Marks one installment as paid for every purchase in [items].
     * [amount] is what was actually paid (default = what is due); the extra over [netDue] is kept as
     * prepaid credit on the card and offsets future owed. Paying from another credit card raises that
     * card's owed with a transfer row (not an expense); paying from debit moves money with a transfer.
     */
    fun payStatement(card: Card, items: List<Purchase>, fromDebit: DebitCard? = null, fromCredit: Card? = null, amount: Double = 0.0, netDue: Double = 0.0, fee: Double = 0.0) = viewModelScope.launch {
        val today = java.time.LocalDate.now().toString()
        if (fromDebit != null && amount > 0) {
            db.transferDao().insert(Transfer(fromRef = "D:" + fromDebit.id, toRef = "C:" + card.id, amount = amount, date = today, note = "Card bill"))
        }
        if (fromCredit != null && fromCredit.id != card.id && amount > 0) {
            val pid = db.purchaseDao().insertIgnore(Purchase(cardId = fromCredit.id, amount = amount, purchaseDate = today, description = "Card bill - ${card.label}", months = 1, isTransfer = true))
            var fid: Long? = null
            if (fee > 0) fid = db.purchaseDao().insertIgnore(Purchase(cardId = fromCredit.id, amount = fee, purchaseDate = today, description = "Card bill fee - ${card.label}", months = 1, category = "Fees"))
            db.transferDao().insert(Transfer(fromRef = "C:" + fromCredit.id, toRef = "C:" + card.id, amount = amount, fee = fee, date = today, note = "Card bill", purchaseId = pid.toInt(), feePurchaseId = fid?.toInt()))
        }
        // netDue already has the card's existing credit taken off it, so that credit is spent by this
        // payment: the new credit is what is left of the overpayment after it, never a negative one.
        val updated = card.copy(
            prepaid = Calculator.creditAfterPayment(amount, netDue, card.prepaid),
            dueOverride = null, owedOverride = null
        )
        if (updated != card) db.cardDao().update(updated)
        db.purchaseDao().updateAll(items.map { it.copy(paidInstallments = it.paidInstallments + 1) })
    }

    // ----- SMS import -----

    /** Non-null while the "pick senders" screen is open. */
    val senders = MutableStateFlow<List<SenderInfo>?>(null)

    /** Non-null while the "pick messages" screen is open (sender address, its messages). */
    val pickMessages = MutableStateFlow<Pair<String, List<SmsMsg>>?>(null)

    fun openImport() = viewModelScope.launch {
        try {
            senders.value = withContext(Dispatchers.IO) { SmsImporter.listSenders(getApplication(), 90) }
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    fun closeImport() { senders.value = null; pickMessages.value = null }

    fun openPick(address: String) = viewModelScope.launch {
        try {
            val msgs = withContext(Dispatchers.IO) { SmsImporter.messagesOf(getApplication(), address, 90) }
            pickMessages.value = address to msgs
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    fun closePick() { pickMessages.value = null }

    /** Imports only the messages the user ticked, onto the chosen card. */
    fun importSelected(card: Card, msgs: List<SmsMsg>) = viewModelScope.launch {
        closeImport()
        val st = withContext(Dispatchers.IO) { SmsImporter.importMessages(getApplication(), card, msgs) }
        message.value = st.summary(); report.value = st
    }

    /**
     * [mapping] maps a sender address to a card id (null = ignore this sender).
     * Saves the senders on the cards, then imports the last [days] days.
     */
    fun applyMappingAndImport(mapping: Map<String, Int?>, days: Int) = viewModelScope.launch {
        closeImport()
        try {
            withContext(Dispatchers.IO) {
                val dao = db.cardDao()
                for (card in dao.all()) {
                    val kept = SmsImporter.senderList(card).filter { it !in mapping.keys }
                    val added = mapping.filter { it.value == card.id }.keys
                    val all = (kept + added).distinct()
                    val newVal = all.joinToString(", ").ifBlank { null }
                    if (newVal != card.smsSender) dao.update(card.copy(smsSender = newVal))
                }
            }
            val stats = withContext(Dispatchers.IO) { SmsImporter.importInboxCredit(getApplication(), days) }
            message.value = stats.describe(days); if (stats.scanned > 0) report.value = stats
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    /** Debit twin of applyMappingAndImport: saves senders on the debit cards, then imports the inbox. */
    fun applyMappingAndImportDebit(mapping: Map<String, Int?>, days: Int) = viewModelScope.launch {
        closeImport()
        try {
            withContext(Dispatchers.IO) {
                val dao = db.debitDao()
                for (card in dao.all()) {
                    val entries = card.smsSender.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val kept = entries.filter { it !in mapping.keys }
                    val added = mapping.filter { it.value == card.id }.keys
                    val all = (kept + added).distinct()
                    val newVal = all.joinToString(", ").ifBlank { null }
                    if (newVal != card.smsSender) dao.update(card.copy(smsSender = newVal))
                }
            }
            val stats = withContext(Dispatchers.IO) { SmsImporter.importInboxDebit(getApplication(), days) }
            message.value = stats.describe(days); if (stats.scanned > 0) report.value = stats
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    /** Debit twin of importSelected: imports the picked messages onto the chosen debit card. */
    fun importSelectedDebit(card: DebitCard, msgs: List<SmsMsg>) = viewModelScope.launch {
        closeImport()
        val st = withContext(Dispatchers.IO) { SmsImporter.importMessagesDebit(getApplication(), card, msgs) }
        message.value = st.summary(); report.value = st
    }

    // ----- backup -----

    private suspend fun photoMap(): Map<String, String>? {
        val ctx = getApplication<Application>()
        if (!Prefs.backupPhotos(ctx)) return null
        val names = db.purchaseDao().everything().mapNotNull { it.photo } + db.expenseDao().all().mapNotNull { it.photo }
        return Photos.exportAll(ctx, names)
    }

    fun exportTo(uri: Uri) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) {
                val (vName, vCode) = Backup.appVersion(getApplication())
                val json = Backup.toJson(db.cardDao().all(), db.purchaseDao().everything(), db.expenseDao().all(), db.recurringDao().all(), db.incomeDao().all(), Prefs.exportAll(getApplication()), db.debitDao().all(), db.debitDao().allDeposits(), db.transferDao().all(), photoMap(), db.deletedSmsDao().all(), db.investDao().allAccounts(), db.investDao().entries(), vName, vCode)
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
            message.value = "Backup saved"
        } catch (e: Exception) {
            message.value = "Backup failed: ${e.message}"
        }
    }

    /** Spreadsheet (CSV) export of purchases + expenses; [ym] null = all months, else only that month. */
    fun exportCsvTo(uri: Uri, ym: java.time.YearMonth?) = viewModelScope.launch {
        try {
            val csv = withContext(Dispatchers.IO) {
                val ps = db.purchaseDao().everything().filter { ym == null || ymOf(it.purchaseDate) == ym }
                val es = db.expenseDao().all().filter { ym == null || ymOf(it.date) == ym }
                val cardNames = db.cardDao().all().associate { it.id to it.label }
                val debitNames = db.debitDao().all().associate { it.id to (it.name + (it.last4?.let { l -> " $l" } ?: "")) }
                Analytics.buildCsv(ps, es, cardNames, debitNames)
            }
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(csv.toByteArray()) }
            }
            message.value = "Sheet saved"
        } catch (e: Exception) {
            message.value = "Sheet export failed: ${e.message}"
        }
    }

    /** Null while a picked file is being read, then what it holds or why it was refused. */
    val restorePreview = MutableStateFlow<Backup.Inspect?>(null)

    /** Reads the picked file and works out what it holds. Nothing in the database is touched here. */
    fun inspectRestore(uri: Uri) = viewModelScope.launch {
        restorePreview.value = null
        val result = withContext(Dispatchers.IO) {
            try {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use { String(it.readBytes()) }
                if (text == null) Backup.Inspect.Bad("The file could not be opened. Nothing was changed.")
                else Backup.inspect(text)
            } catch (e: Exception) {
                Backup.Inspect.Bad("The file could not be opened. Nothing was changed.")
            }
        }
        restorePreview.value = result
    }

    fun clearRestorePreview() { restorePreview.value = null }

    /** Replaces everything with [data], which the preview already showed. */
    fun applyRestore(data: Backup.Data) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) {
                db.withTransaction {
                    db.investDao().deleteAllEntries()
                    db.investDao().deleteAllAccounts()
                    db.transferDao().deleteAll()
                    db.expenseDao().deleteAll()
                    db.recurringDao().deleteAll()
                    db.incomeDao().deleteAll()
                    db.debitDao().deleteAllDeposits()
                    db.debitDao().deleteAll()
                    db.purchaseDao().deleteAll()
                    db.cardDao().deleteAll()
                    data.cards.forEach { db.cardDao().insert(it) }
                    data.purchases.forEach { db.purchaseDao().insert(it) }
                    data.expenses.forEach { db.expenseDao().insert(it) }
                    data.recurring.forEach { db.recurringDao().insert(it) }
                    data.income.forEach { db.incomeDao().insert(it) }
                    data.debitCards.forEach { db.debitDao().insert(it) }
                    data.deposits.forEach { db.debitDao().insertDeposit(it) }
                    data.transfers.forEach { db.transferDao().insert(it) }
                    data.investAccounts.forEach { db.investDao().insertAccount(it) }
                    data.investEntries.forEach { db.investDao().insertEntry(it) }
                    if (data.deletedSmsKeys.isNotEmpty()) db.deletedSmsDao().addAll(data.deletedSmsKeys.map { DeletedSmsKey(it) })
                }
                Photos.importAll(getApplication(), data.photos)
                data.settings?.let { Prefs.importAll(getApplication(), it) }
                cashStart.value = Prefs.cashStart(getApplication())
            }
            message.value = "Restored ${data.cards.size} cards, ${data.purchases.size} purchases, ${data.expenses.size} expenses" + (if (data.settings != null) " and settings. Reopen the app to apply theme and lock." else "")
        } catch (e: Exception) {
            message.value = "Restore failed, nothing changed: ${e.message}"
        } finally {
            restorePreview.value = null
        }
    }
}
