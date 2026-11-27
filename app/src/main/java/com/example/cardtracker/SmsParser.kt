package com.example.cardtracker

import android.content.Context
import android.net.Uri
import java.time.Instant
import java.time.ZoneId

/**
 * Everything you may need to tune once real bank messages are available lives in this file:
 * the word lists and regexes below.
 */
data class ParsedTx(val amount: Double, val merchant: String?, val last4: String?, val debit: Boolean = false)

object SmsParser {

    // Words that mean "this is NOT a purchase" (checked first).
    val ignoreWords = listOf(
        "otp", "one time", "one-time", "verification code", "password",
        "refund", "reversal", "credited", "received", "payment received",
        "thank you for your payment", "استرداد", "تم استلام", "تم سداد", "ايداع", "إيداع"
    )

    // At least one of these must appear for the message to count as a purchase.
    val spendWords = listOf(
        "purchase", "spent", "debited", "debit", "charged", "withdrawal", "withdrawn",
        "pos", "payment of", "transaction", "paid",
        "شراء", "خصم", "سحب", "عملية", "عمليه"
    )

    private const val CUR = "(?<![A-Za-z])(?:EGP|E\\.G\\.P|LE|L\\.E|جنيه|ج\\.م)(?![A-Za-z])"
    private const val NUM = "([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)"

    val amountRegexes = listOf(
        Regex("$CUR\\s*$NUM", RegexOption.IGNORE_CASE),
        Regex("$NUM\\s*$CUR", RegexOption.IGNORE_CASE)
    )

    val merchantRegexes = listOf(
        Regex("(?:\\bat\\b|@)\\s*([^\\n]{2,40}?)(?=\\s+(?:on|with|using|for|dated|date)\\b|[.,;\\n]|$)", RegexOption.IGNORE_CASE),
        Regex("(?:لدى|عند)\\s+([^\\n]{2,40}?)(?=\\s+(?:في|بتاريخ|يوم)\\b|[.,;\\n]|$)")
    )

    // valU "plan accepted" style: "... لدفع 398.0 من amazon Retail Ecommerce" (no currency word, no card digits).
    val planRegexes = listOf(
        Regex("لدفع\\s*$NUM\\s*(?:جنيه)?\\s*(?:من|في|لدى|عند)\\s+([^\\n]{2,60})")
    )

    private fun westernDigits(t: String) = buildString {
        for (ch in t) append(
            when (ch) {
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                else -> ch
            }
        )
    }

    val last4Regex = Regex("(?:ending(?:\\s+with)?|card|xx+|\\*+|رقم)\\s*[:#-]?\\s*(\\d{4})\\b", RegexOption.IGNORE_CASE)

    /** True for debit-card messages (only credit cards are imported). */
    fun isDebit(body: String): Boolean {
        val l = body.lowercase()
        val credit = l.contains("credit") || l.contains("ائتمان") || l.contains("كريديت")
        val debit = Regex("\\bdebit\\b").containsMatchIn(l) || l.contains("ديبت") ||
            l.contains("بطاقة الخصم") || l.contains("كارت الخصم")
        return debit && !credit
    }

    fun parse(body: String): ParsedTx? {
        val text = westernDigits(body.trim())
        val lower = text.lowercase()

        for (r in planRegexes) {
            val m = r.find(text) ?: continue
            val a = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: continue
            return ParsedTx(a, "valU: " + m.groupValues[2].trim().trimEnd('.', ','), null)
        }
        if (ignoreWords.any { lower.contains(it) }) return null
        if (spendWords.none { lower.contains(it) }) return null

        val amountText = amountRegexes
            .mapNotNull { it.find(text) }
            .minByOrNull { it.range.first }
            ?.groupValues?.get(1) ?: return null
        val amount = amountText.replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0) return null

        val merchant = merchantRegexes
            .firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotBlank() }
        val last4 = last4Regex.find(text)?.groupValues?.get(1)
        return ParsedTx(amount, merchant, last4, isDebit(text))
    }
}

data class SenderInfo(val address: String, val count: Int, val lastBody: String, val lastDate: Long)

data class SmsMsg(val id: Long, val address: String, val body: String, val date: Long)

data class ImportStats(
    val scanned: Int = 0,
    val added: Int = 0,
    val duplicate: Int = 0,
    val unparsed: Int = 0,
    val ignored: Int = 0,
    val otherSenders: Int = 0
) {
    fun describe(days: Int): String =
        if (scanned == 0) {
            "No messages from the selected senders in the last $days days" +
                (if (otherSenders > 0) " ($otherSenders messages from other senders were skipped)" else "") +
                ". Check the sender-to-card choices."
        } else summary()

    fun summary(): String =
        "Scanned $scanned messages: $added added, $duplicate already imported, " +
            "$unparsed could not be read, $ignored ignored (OTP, refund...). Debit messages are saved as Debit expenses."
}

object SmsImporter {
    enum class Result { ADDED, DUPLICATE, UNPARSED, IGNORED, NO_CARD }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A card's smsSender can hold several senders separated by commas. */
    fun senderList(card: Card): List<String> =
        card.smsSender.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /** Cards whose sender list contains this sender (exact match, or a typed name inside the sender). */
    fun matchCards(cards: List<Card>, sender: String): List<Card> {
        val n = norm(sender)
        if (n.isEmpty()) return emptyList()
        return cards.filter { c ->
            senderList(c).any { entry ->
                val cs = norm(entry)
                cs.isNotEmpty() && (n == cs || (cs.length >= 3 && n.contains(cs)))
            }
        }
    }

    private fun skipResult(body: String): Result {
        val lower = body.lowercase()
        return if (SmsParser.ignoreWords.any { lower.contains(it) }) Result.IGNORED else Result.UNPARSED
    }

    private suspend fun insert(ctx: Context, db: AppDatabase, card: Card, parsed: ParsedTx, sender: String, body: String, millis: Long): Result {
        val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val key = (sender + "|" + body.trim() + "|" + date).hashCode().toString() + "-" + body.trim().length
        val desc = parsed.merchant ?: "SMS purchase"
        val cat = Prefs.categoryFor(ctx, desc)
        if (parsed.debit) {
            val ed = db.expenseDao()
            val same = ed.similar(parsed.amount, date, desc)
            if (same.isNotEmpty()) {
                val keyless = same.firstOrNull { it.smsKey == null }
                if (keyless != null && same.none { it.smsKey == key }) ed.update(keyless.copy(smsKey = key))
                return Result.DUPLICATE
            }
            val id = ed.insertIgnore(Expense(amount = parsed.amount, date = date, merchant = desc, category = cat, type = "DEBIT", smsKey = key))
            return if (id == -1L) Result.DUPLICATE else Result.ADDED
        }
        // Already imported earlier (also catches old rows without a key, and rows in the Trash)?
        val same = db.purchaseDao().similar(parsed.amount, date, desc)
        if (same.any { it.smsKey == key }) return Result.DUPLICATE
        val keyless = same.firstOrNull { it.smsKey == null }
        if (keyless != null) {
            db.purchaseDao().update(keyless.copy(smsKey = key))
            return Result.DUPLICATE
        }
        val id = db.purchaseDao().insertIgnore(
            Purchase(
                cardId = card.id,
                amount = parsed.amount,
                purchaseDate = date,
                description = desc,
                category = cat,
                smsKey = key
            )
        )
        return if (id == -1L) Result.DUPLICATE else Result.ADDED
    }

    /** Live/bulk path: the card is found from the sender mapping. */
    suspend fun handle(ctx: Context, sender: String, body: String, millis: Long): Result {
        val db = AppDatabase.get(ctx)
        val matches = matchCards(db.cardDao().all(), sender)
        if (matches.isEmpty()) return Result.NO_CARD
        val parsed = SmsParser.parse(body) ?: return skipResult(body)
        // Several cards from the same sender: pick by last 4 digits when the message has them.
        val card = matches.firstOrNull { parsed.last4 != null && it.last4 == parsed.last4 }
            ?: matches.firstOrNull { it.last4 == null }
            ?: matches.first()
        return insert(ctx, db, card, parsed, sender, body, millis)
    }

    /** Manual path: the user picked the messages and the card. */
    suspend fun importMessages(ctx: Context, card: Card, msgs: List<SmsMsg>): ImportStats {
        val db = AppDatabase.get(ctx)
        var st = ImportStats()
        for (m in msgs) {
            val parsed = SmsParser.parse(m.body)
            val r = if (parsed == null) skipResult(m.body) else insert(ctx, db, card, parsed, m.address, m.body, m.date)
            st = st.copy(scanned = st.scanned + 1)
            st = when (r) {
                Result.ADDED -> st.copy(added = st.added + 1)
                Result.DUPLICATE -> st.copy(duplicate = st.duplicate + 1)
                Result.UNPARSED -> st.copy(unparsed = st.unparsed + 1)
                Result.IGNORED -> st.copy(ignored = st.ignored + 1)
                Result.NO_CARD -> st
            }
        }
        return st
    }

    private fun readInbox(ctx: Context, days: Int, address: String? = null): List<SmsMsg> {
        val since = System.currentTimeMillis() - days * 24L * 3600 * 1000
        val rows = mutableListOf<SmsMsg>()
        val sel = if (address == null) "date > ?" else "date > ? AND address = ?"
        val args = if (address == null) arrayOf(since.toString()) else arrayOf(since.toString(), address)
        ctx.contentResolver.query(
            Uri.parse("content://sms/inbox"),
            arrayOf("_id", "address", "body", "date"),
            sel, args, "date ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                rows += SmsMsg(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3))
            }
        }
        return rows
    }

    /** Every message of one sender, newest first. */
    fun messagesOf(ctx: Context, address: String, days: Int): List<SmsMsg> =
        readInbox(ctx, days, address).sortedByDescending { it.date }

    /** Every sender found in the inbox over the last [days] days, newest first. */
    fun listSenders(ctx: Context, days: Int): List<SenderInfo> =
        readInbox(ctx, days)
            .filter { it.address.isNotBlank() }
            .groupBy { it.address }
            .map { (addr, msgs) ->
                val last = msgs.maxByOrNull { it.date }!!
                SenderInfo(addr, msgs.size, last.body, last.date)
            }
            .sortedByDescending { it.lastDate }

    /** Imports inbox messages of the last [days] days from senders that are mapped to a card. */
    suspend fun importInbox(ctx: Context, days: Int = 30): ImportStats {
        var st = ImportStats()
        for (m in readInbox(ctx, days)) {
            st = when (handle(ctx, m.address, m.body, m.date)) {
                Result.ADDED -> st.copy(scanned = st.scanned + 1, added = st.added + 1)
                Result.DUPLICATE -> st.copy(scanned = st.scanned + 1, duplicate = st.duplicate + 1)
                Result.UNPARSED -> st.copy(scanned = st.scanned + 1, unparsed = st.unparsed + 1)
                Result.IGNORED -> st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1)
                Result.NO_CARD -> st.copy(otherSenders = st.otherSenders + 1)
            }
        }
        return st
    }
}
