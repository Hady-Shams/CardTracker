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

    fun savePurchase(p: Purchase) = viewModelScope.launch {
        if (p.id == 0) db.purchaseDao().insert(p) else db.purchaseDao().update(p)
    }

    /** Moves a purchase to the Trash (it can be restored). */
    fun trashPurchase(p: Purchase) = viewModelScope.launch {
        db.purchaseDao().update(p.copy(deletedAt = System.currentTimeMillis()))
    }

    fun restorePurchase(p: Purchase) = viewModelScope.launch {
        db.purchaseDao().update(p.copy(deletedAt = null))
    }

    fun deleteForever(p: Purchase) = viewModelScope.launch { db.purchaseDao().delete(p) }

    fun emptyTrash() = viewModelScope.launch { db.purchaseDao().emptyTrash() }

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
        if (card.dueOverride != null) db.cardDao().update(card.copy(dueOverride = null))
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
                val json = Backup.toJson(db.cardDao().all(), db.purchaseDao().everything())
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
            message.value = "Backup saved"
        } catch (e: Exception) {
            message.value = "Backup failed: ${e.message}"
        }
    }

    fun restoreFrom(uri: Uri) = viewModelScope.launch {
        try {
            val (cs, ps) = withContext(Dispatchers.IO) {
                val text = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
                Backup.parse(text)
            }
            withContext(Dispatchers.IO) {
                db.withTransaction {
                    db.purchaseDao().deleteAll()
                    db.cardDao().deleteAll()
                    cs.forEach { db.cardDao().insert(it) }
                    ps.forEach { db.purchaseDao().insert(it) }
                }
            }
            message.value = "Restored ${cs.size} cards and ${ps.size} purchases"
        } catch (e: Exception) {
            message.value = "Restore failed, nothing changed: ${e.message}"
        }
    }
}
