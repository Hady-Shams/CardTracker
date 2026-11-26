package com.example.cardtracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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

    val smsLog: StateFlow<List<SmsLog>> = db.smsLogDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** One-shot message shown as a snackbar. */
    val message = MutableStateFlow<String?>(null)

    fun saveCard(card: Card) = viewModelScope.launch {
        if (card.id == 0) db.cardDao().insert(card) else db.cardDao().update(card)
    }

    fun deleteCard(card: Card) = viewModelScope.launch {
        db.cardDao().delete(card)
    }

    fun savePurchase(p: Purchase) = viewModelScope.launch {
        if (p.id == 0) db.purchaseDao().insert(p) else db.purchaseDao().update(p)
    }

    fun deletePurchase(p: Purchase) = viewModelScope.launch {
        db.purchaseDao().delete(p)
    }

    /** Marks one installment as paid for every purchase in [items]. */
    fun payStatement(items: List<Purchase>) = viewModelScope.launch {
        db.purchaseDao().updateAll(items.map { it.copy(paidInstallments = it.paidInstallments + 1) })
    }

    /** Non-null while the "pick senders" dialog is open. */
    val senders = MutableStateFlow<List<SenderInfo>?>(null)

    fun openImport() = viewModelScope.launch {
        try {
            senders.value = withContext(Dispatchers.IO) { SmsImporter.listSenders(getApplication(), 90) }
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    fun closeImport() { senders.value = null }

    /**
     * [mapping] maps a sender address to a card id (null = not a card sender).
     * Saves the senders on the cards, then imports the last [days] days.
     */
    fun applyMappingAndImport(mapping: Map<String, Int?>, days: Int) = viewModelScope.launch {
        senders.value = null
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

    /** Re-run the import for already mapped senders. */
    fun importInbox(days: Int = 30) = viewModelScope.launch {
        try {
            val stats = withContext(Dispatchers.IO) { SmsImporter.importInbox(getApplication(), days) }
            message.value = stats.describe(days)
        } catch (e: SecurityException) {
            message.value = "SMS permission is missing"
        }
    }

    fun clearSmsLog() = viewModelScope.launch { db.smsLogDao().clear() }
}
