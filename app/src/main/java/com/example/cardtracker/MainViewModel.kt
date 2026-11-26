package com.example.cardtracker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    fun importInbox() = viewModelScope.launch {
        message.value = try {
            val n = SmsImporter.importInbox(getApplication(), 30)
            if (n == 0) "No new purchases found in the last 30 days" else "Imported $n purchase(s) from SMS"
        } catch (e: SecurityException) {
            "SMS permission is missing"
        }
    }

    fun clearSmsLog() = viewModelScope.launch { db.smsLogDao().clear() }
}
