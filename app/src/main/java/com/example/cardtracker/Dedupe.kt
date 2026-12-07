package com.example.cardtracker

import java.time.LocalDate
import java.util.Locale

/**
 * Where a bank message came from, as a stable key.
 * "app:<package>" for a notification, "sms:<sender>" for an SMS.
 */
object Sources {
    fun app(pkg: String) = "app:" + pkg
    fun sms(sender: String) = "sms:" + sender.lowercase(Locale.US).filter { it.isLetterOrDigit() }
    fun isApp(s: String?) = s != null && s.startsWith("app:")
    fun isSms(s: String?) = s != null && s.startsWith("sms:")
    fun key(s: String?) = s?.substringAfter(':', "") ?: ""
}

/** One transaction as the dedupe logic sees it, free of the database so it can be unit tested. */
data class TxFacts(
    val amount: Double,
    val date: String,        // yyyy-MM-dd
    val merchant: String,
    val cardRef: String?,    // "C:<id>", "D:<id>", or null when the card is not known
    val type: String,        // CREDIT, DEBIT, DEPOSIT, TRANSFER
    val channel: Char        // 'S' SMS, 'N' notification
)

/**
 * Two different jobs, kept apart on purpose:
 *  - replay keys: the same source sending the same thing again (a re-posted notification, a re-read SMS).
 *  - sameCharge: one charge that arrived twice, once by SMS and once by notification.
 */
object Dedupe {

    fun amountKey(a: Double): String = String.format(Locale.US, "%.2f", a)

    /** Merchant reduced to what matters, so "Amazon.eg" and "AMAZON MKTPLACE" still talk. */
    fun normMerchant(m: String?): String =
        (m ?: "").lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(24)

    fun channelOf(smsKey: String?): Char = if (smsKey != null && smsKey.startsWith("N:")) 'N' else 'S'

    fun replaySmsKey(sender: String, body: String, date: String): String =
        "S:" + (sender + "|" + body.trim() + "|" + date).hashCode().toString() + "-" + body.trim().length

    fun replayNotifKey(pkg: String, notifKey: String, text: String, date: String): String =
        "N:" + (pkg + "|" + notifKey + "|" + text.trim() + "|" + date).hashCode().toString() + "-" + text.trim().length

    /** Identity of the charge itself, ignoring the channel. Stored when the user deletes an entry. */
    fun contentSig(f: TxFacts): String =
        "C|" + amountKey(f.amount) + "|" + f.date + "|" + normMerchant(f.merchant) + "|" + (f.cardRef ?: "-") + "|" + f.type

    /**
     * Banks word the same shop differently: "AMAZON MKTPLACE" and "Amazon.eg" are one shop.
     * Same opening letters count as the same shop; the caller always asks for the same card,
     * amount and day as well, so this never decides on its own.
     */
    fun merchantAgrees(ma: String, mb: String): Boolean {
        if (ma.isEmpty() || mb.isEmpty()) return false
        if (ma == mb) return true
        val shorter = if (ma.length <= mb.length) ma else mb
        val longer = if (ma.length <= mb.length) mb else ma
        // "TALABAT" inside "Talabat Egypt" is the same shop; "Uber" inside "Uber Eats" is not.
        if (shorter.length >= 6 && longer.contains(shorter)) return true
        return ma.length >= 6 && mb.length >= 6 && ma.take(6) == mb.take(6)
    }

    /** True when a stored "C|" signature describes the same charge as [f], allowing a day either side. */
    fun sigMatches(sig: String, f: TxFacts, dates: Set<String>): Boolean {
        val p = sig.split("|")
        if (p.size < 6 || p[0] != "C") return false
        if (p[1] != amountKey(f.amount)) return false
        if (!dates.contains(p[2])) return false
        if (p[4] != (f.cardRef ?: "-")) return false
        if (p[5] != f.type) return false
        return merchantAgrees(p[3], normMerchant(f.merchant))
    }

    fun datesAround(date: String): List<String> {
        val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return listOf(date)
        return listOf(d.minusDays(1).toString(), date, d.plusDays(1).toString())
    }

    /**
     * True only when two rows are one charge seen twice: same amount, same card, same kind of
     * transaction, a merchant that agrees, a date within a day, and a different channel.
     * Anything missing (no card, no merchant) means "not proven", and the caller keeps the new row.
     */
    fun sameCharge(a: TxFacts, b: TxFacts): Boolean {
        if (a.channel == b.channel) return false
        val ca = a.cardRef
        val cb = b.cardRef
        if (ca == null || cb == null || ca != cb) return false
        if (a.type != b.type) return false
        if (Math.abs(a.amount - b.amount) > 0.005) return false
        if (!datesAround(a.date).contains(b.date)) return false
        return merchantAgrees(normMerchant(a.merchant), normMerchant(b.merchant))
    }
}
