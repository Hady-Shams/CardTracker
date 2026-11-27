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

    /** One-shot message shown as a snackbar. */
    val message = MutableStateFlow<String?>(null)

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
    fun deleteExpenseForever(e: Expense) = viewModelScope.launch { db.expenseDao().delete(e) }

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
        db.purchaseDao().update(p.copy(deletedAt = System.currentTimeMillis()))
    }

    fun restorePurchase(p: Purchase) = viewModelScope.launch {
        db.purchaseDao().update(p.copy(deletedAt = null))
    }

    fun deleteForever(p: Purchase) = viewModelScope.launch { db.purchaseDao().delete(p) }

    fun emptyTrash() = viewModelScope.launch { db.purchaseDao().emptyTrash(); db.expenseDao().emptyTrash() }

    fun savePurchases(list: List<Purchase>) = viewModelScope.launch { db.purchaseDao().updateAll(list) }

    /** Puts back what Mark paid changed. */
    fun undoPay(card: Card, items: List<Purchase>) = viewModelScope.launch {
        db.purchaseDao().updateAll(items)
        db.cardDao().update(card)
    }

    /** Reverts the most recently paid pay date of a card (Mark unpaid). */
    fun unpayLast(card: Card, purchases: List<Purchase>) = viewModelScope.launch {
        val paid = purchases.filter { it.cardId == card.id && it.paidInstallments > 0 }
        val latest = paid.maxOfOrNull { Calculator.installmentPayDate(card, it, it.paidInstallments - 1) } ?: return@launch
        val back = paid.filter { Calculator.installmentPayDate(card, it, it.paidInstallments - 1) == latest }
        db.purchaseDao().updateAll(back.map { it.copy(paidInstallments = it.paidInstallments - 1) })
        message.value = "Marked unpaid: ${back.size} purchase(s) for $latest"
    }

    /** Marks one installment as paid for every purchase in [items]. */
    fun payStatement(card: Card, items: List<Purchase>) = viewModelScope.launch {
        db.purchaseDao().updateAll(items.map { it.copy(paidInstallments = it.paidInstallments + 1) })
        if (card.dueOverride != null || card.owedOverride != null) db.cardDao().update(card.copy(dueOverride = null, owedOverride = null))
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
        message.value = st.summary()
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
            val stats = withContext(Dispatchers.IO) { SmsImporter.importInbox(getApplication(), days) }
            message.value = stats.describe(days)
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    // ----- backup -----

    fun exportTo(uri: Uri) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) {
                val json = Backup.toJson(db.cardDao().all(), db.purchaseDao().everything(), db.expenseDao().all(), db.recurringDao().all(), db.incomeDao().all(), Prefs.exportAll(getApplication()))
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
            message.value = "Backup saved"
        } catch (e: Exception) {
            message.value = "Backup failed: ${e.message}"
        }
    }

    fun restoreFrom(uri: Uri) = viewModelScope.launch {
        try {
            val data = withContext(Dispatchers.IO) {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
                Backup.parse(text)
            }
            withContext(Dispatchers.IO) {
                db.withTransaction {
                    db.expenseDao().deleteAll()
                    db.recurringDao().deleteAll()
                    db.incomeDao().deleteAll()
                    db.purchaseDao().deleteAll()
                    db.cardDao().deleteAll()
                    data.cards.forEach { db.cardDao().insert(it) }
                    data.purchases.forEach { db.purchaseDao().insert(it) }
                    data.expenses.forEach { db.expenseDao().insert(it) }
                    data.recurring.forEach { db.recurringDao().insert(it) }
                    data.income.forEach { db.incomeDao().insert(it) }
                }
                data.settings?.let { Prefs.importAll(getApplication(), it) }
            }
            message.value = "Restored ${data.cards.size} cards, ${data.purchases.size} purchases, ${data.expenses.size} expenses" + (if (data.settings != null) " and settings. Reopen the app to apply theme and lock." else "")
        } catch (e: Exception) {
            message.value = "Restore failed, nothing changed: ${e.message}"
        }
    }
}
