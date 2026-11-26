package com.example.cardtracker

import android.content.Context
import android.net.Uri
import java.time.Instant
import java.time.ZoneId

/**
 * Everything you may need to tune once real bank messages are available lives in this file:
 * the word lists and regexes below.
 */
data class ParsedTx(val amount: Double, val merchant: String?, val last4: String?)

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
        return ParsedTx(amount, merchant, last4)
    }
}

object SmsImporter {
    enum class Result { ADDED, DUPLICATE, UNPARSED, IGNORED, NO_CARD }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Finds the card this message belongs to, based on the card's "SMS sender name". */
    fun matchCards(cards: List<Card>, sender: String): List<Card> {
        val n = norm(sender)
        if (n.isEmpty()) return emptyList()
        return cards.filter { c ->
            val cs = c.smsSender?.let { norm(it) }.orEmpty()
            cs.isNotEmpty() && (n == cs || n.contains(cs) || cs.contains(n))
        }
    }

    suspend fun handle(ctx: Context, sender: String, body: String, millis: Long): Result {
        val db = AppDatabase.get(ctx)
        val matches = matchCards(db.cardDao().all(), sender)
        if (matches.isEmpty()) return Result.NO_CARD

        val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val log = db.smsLogDao()

        val parsed = SmsParser.parse(body)
        if (parsed == null) {
            val lower = body.lowercase()
            val status = if (SmsParser.ignoreWords.any { lower.contains(it) }) "IGNORED" else "UNPARSED"
            log.insert(SmsLog(sender = sender, body = body, receivedAt = millis, status = status))
            log.trim()
            return if (status == "IGNORED") Result.IGNORED else Result.UNPARSED
        }

        // Several cards from the same bank: pick by last 4 digits when the message has them.
        val card = matches.firstOrNull { parsed.last4 != null && it.last4 == parsed.last4 }
            ?: matches.firstOrNull { it.last4 == null }
            ?: matches.first()

        val key = (sender + "|" + body.trim() + "|" + date).hashCode().toString() + "-" + body.trim().length
        val id = db.purchaseDao().insertIgnore(
            Purchase(
                cardId = card.id,
                amount = parsed.amount,
                purchaseDate = date,
                description = parsed.merchant ?: "SMS purchase",
                smsKey = key
            )
        )
        val dup = id == -1L
        log.insert(SmsLog(sender = sender, body = body, receivedAt = millis, status = if (dup) "DUPLICATE" else "ADDED"))
        log.trim()
        return if (dup) Result.DUPLICATE else Result.ADDED
    }

    /** Reads the SMS inbox for the last [days] days and imports matching messages. Returns number added. */
    suspend fun importInbox(ctx: Context, days: Int = 30): Int {
        val since = System.currentTimeMillis() - days * 24L * 3600 * 1000
        var added = 0
        val rows = mutableListOf<Triple<String, String, Long>>()
        ctx.contentResolver.query(
            Uri.parse("content://sms/inbox"),
            arrayOf("address", "body", "date"),
            "date > ?", arrayOf(since.toString()), "date ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                rows += Triple(c.getString(0) ?: "", c.getString(1) ?: "", c.getLong(2))
            }
        }
        for ((a, b, d) in rows) {
            if (handle(ctx, a, b, d) == Result.ADDED) added++
        }
        return added
    }
}
