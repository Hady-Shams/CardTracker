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

/** A bank statement message: what the card owes for the month, when it is due, and the points balance. */
data class ParsedStatement(
    val amount: Double? = null, val minimum: Double? = null,
    val due: String? = null,    // yyyy-MM-dd
    val month: String? = null,  // yyyy-MM
    val points: Int? = null
) {
    val nothing: Boolean get() = amount == null && minimum == null && due == null && month == null && points == null
}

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

    private fun westernDigitsPriv(t: String) = westernDigits(t)

    fun westernDigits(t: String) = buildString {
        for (ch in t) append(
            when (ch) {
                in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                else -> ch
            }
        )
    }

    val last4Regex = Regex("(?:ending(?:\\s+with)?|card|xx+|\\*+|رقم)\\s*[:#-]?\\s*(\\d{4})\\b", RegexOption.IGNORE_CASE)

    val depositWords = listOf(
        "credited", "received", "deposit", "salary", "incoming transfer", "transfer received",
        "تم استلام", "ايداع", "إيداع", "تم إضافة", "تم اضافة", "تحويل وارد", "راتب"
    )
    private val notDeposit = listOf(
        "otp", "one time", "one-time", "verification code", "password", "refund", "reversal", "استرداد",
        "thank you for your payment", "payment received", "تم سداد"
    )

    /** Money coming IN to a debit card (salary, transfer, deposit). Null if it is not one. */
    fun parseDeposit(body: String): ParsedTx? {
        val text = westernDigits(body.trim())
        val lower = text.lowercase()
        if (notDeposit.any { lower.contains(it) }) return null
        if (depositWords.none { lower.contains(it) }) return null
        val amountText = amountRegexes.mapNotNull { it.find(text) }.minByOrNull { it.range.first }?.groupValues?.get(1) ?: return null
        val amount = amountText.replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0) return null
        return ParsedTx(amount, null, last4Regex.find(text)?.groupValues?.get(1))
    }

    private val balanceRegex = Regex("avail(?:able)?\\s*bal(?:ance)?\\.?\\s*:?\\s*(?:EGP|E\\.G\\.P|LE|L\\.E)?\\s*$NUM", RegexOption.IGNORE_CASE)

    /** "available bal.EGP294.49" style balance inside a bank message. */
    fun balanceOf(body: String): Double? =
        balanceRegex.find(westernDigits(body))?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

    fun last4Of(body: String): String? = last4Regex.find(westernDigits(body))?.groupValues?.get(1)

    /** The card digits in a statement, where the bank writes them as "6264****". */
    fun statementLast4Of(body: String): String? {
        val t = westernDigits(body)
        return last4Of(t) ?: Regex("(\\d{4})\\s*\\*{2,}").find(t)?.groupValues?.get(1)
    }

    // ----- statements: "your statement for November is X, minimum Y, due before D, points P" -----

    // Written in plain Arabic (see plainArabic): alef without hamza, yaa, and haa for taa marbuta.
    private val statementWords = listOf("statement", "بيان", "كشف حساب", "كشف الحساب")
    private val minimumWords = listOf("minimum", "الحد الادني", "اقل مبلغ")
    private val dueWords = listOf("due", "السداد", "الاستحقاق", "استحقاق", "قبل", "before")
    private val pointsWords = listOf("points", "النقاط", "نقاط")

    private val arabicMonths = linkedMapOf(
        "يناير" to 1, "فبراير" to 2, "مارس" to 3, "ابريل" to 4, "مايو" to 5, "يونيو" to 6, "يونيه" to 6,
        "يوليو" to 7, "يوليه" to 7, "اغسطس" to 8, "سبتمبر" to 9, "اكتوبر" to 10, "نوفمبر" to 11, "ديسمبر" to 12
    )
    private val englishMonths = listOf(
        "january", "february", "march", "april", "may", "june",
        "july", "august", "september", "october", "november", "december"
    )

    /** Arabic letters typed several ways, and the marks on them, folded to one form for matching. */
    fun plainArabic(t: String): String = buildString {
        for (ch in t) when (ch) {
            in '\u064B'..'\u0652' -> {}          // harakat
            '\u0640' -> {}                        // tatweel
            'أ', 'إ', 'آ' -> append('ا')
            'ى' -> append('ي')
            'ة' -> append('ه')
            else -> append(ch)
        }
    }

    // A statement writes the pound as "جم" as often as "جنيه" or "ج.م", so it gets its own set.
    private const val ST_CUR = "(?<![A-Za-z])(?:EGP|E\\.G\\.P|LE|L\\.E|جنيه|ج\\.م|جم)(?![A-Za-z])"
    private val stAmountRegexes = listOf(
        Regex("$ST_CUR\\s*$NUM", RegexOption.IGNORE_CASE),
        Regex("$NUM\\s*$ST_CUR", RegexOption.IGNORE_CASE)
    )

    private val numRegex = Regex(NUM)
    private val decimalRegex = Regex("([0-9]{1,3}(?:,[0-9]{3})*\\.[0-9]{1,2})")
    private val dmyRegex = Regex("(\\d{1,2})\\s*[/\\-.]\\s*(\\d{1,2})\\s*[/\\-.]\\s*(\\d{4})")
    private val isoRegex = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

    /** The first number in [t] starting at [from], looking [span] characters ahead. */
    private fun numAfter(t: String, from: Int, span: Int = 40): Double? {
        val a = from.coerceIn(0, t.length)
        val seg = t.substring(a, (a + span).coerceAtMost(t.length))
        val m = numRegex.find(seg) ?: return null
        return m.groupValues[1].replace(",", "").toDoubleOrNull()
    }

    /** First place one of [words] appears, with its length, so the number after it can be read. */
    private fun firstOf(t: String, words: List<String>): Pair<Int, Int>? =
        words.mapNotNull { w -> t.indexOf(w).takeIf { it >= 0 }?.let { it to w.length } }.minByOrNull { it.first }

    /**
     * Reads a statement message. Null when the message is not one: it needs a statement word and at
     * least one of a minimum, a points balance or a due word, so ordinary purchase messages never
     * land here. Amounts are absolute: the bank writes them negative.
     */
    fun parseStatement(body: String): ParsedStatement? {
        val text = plainArabic(westernDigits(body.trim()))
        val low = text.lowercase()
        if (statementWords.none { low.contains(it) }) return null
        val minHit = firstOf(low, minimumWords)
        val ptsHit = firstOf(low, pointsWords)
        val dueHit = firstOf(low, dueWords)
        if (minHit == null && ptsHit == null && dueHit == null) return null

        // Money in the message, in the order it is written. Amounts with a currency word win; when the
        // message writes them bare, a number with a decimal point stands in (points and years have none).
        val tagged = stAmountRegexes.flatMap { r ->
            r.findAll(text).mapNotNull { m -> m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { m.range.first to it } }
        }.sortedBy { it.first }
        val money: List<Pair<Int, Double>> = if (tagged.isNotEmpty()) tagged else decimalRegex.findAll(text)
            .mapNotNull { m -> m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { m.range.first to it } }
            .sortedBy { it.first }.toList()
        val beforeMin = if (minHit != null) money.filter { it.first < minHit.first } else emptyList()
        val statementAmount = (beforeMin.lastOrNull() ?: money.firstOrNull())?.second?.let { kotlin.math.abs(it) }
        val minimum = minHit?.let { numAfter(text, it.first + it.second) }?.let { kotlin.math.abs(it) }
        val points = ptsHit?.let { numAfter(text, it.first + it.second) }?.let { kotlin.math.abs(it).toInt() }

        // Dates, dd/MM/yyyy or yyyy-MM-dd, with where each one sits.
        val dates = (dmyRegex.findAll(text).mapNotNull { m ->
            val d = m.groupValues[1].toIntOrNull(); val mo = m.groupValues[2].toIntOrNull(); val y = m.groupValues[3].toIntOrNull()
            if (d == null || mo == null || y == null) null
            else runCatching { java.time.LocalDate.of(y, mo, d) }.getOrNull()?.let { m.range.first to it }
        } + isoRegex.findAll(text).mapNotNull { m ->
            val y = m.groupValues[1].toIntOrNull(); val mo = m.groupValues[2].toIntOrNull(); val d = m.groupValues[3].toIntOrNull()
            if (d == null || mo == null || y == null) null
            else runCatching { java.time.LocalDate.of(y, mo, d) }.getOrNull()?.let { m.range.first to it }
        }).sortedBy { it.first }
        val dueDate = (dueHit?.let { h -> dates.firstOrNull { it.first >= h.first + h.second } } ?: dates.firstOrNull())?.second

        // The month the statement covers: a month name, taken before the due words when there is a choice.
        val monthHits = mutableListOf<Pair<Int, Int>>()
        arabicMonths.forEach { (name, n) ->
            var i = low.indexOf(name)
            while (i >= 0) { monthHits += i to n; i = low.indexOf(name, i + 1) }
        }
        englishMonths.forEachIndexed { idx, name ->
            var i = low.indexOf(name)
            while (i >= 0) { monthHits += i to idx + 1; i = low.indexOf(name, i + 1) }
        }
        val monthHit = (dueHit?.let { h -> monthHits.filter { it.first < h.first }.minByOrNull { it.first } }) ?: monthHits.minByOrNull { it.first }
        val yearAfterMonth = monthHit?.let { h ->
            Regex("(20\\d{2})").find(text.substring(h.first, (h.first + 40).coerceAtMost(text.length)))?.groupValues?.get(1)?.toIntOrNull()
        }
        val month = monthHit?.let { h ->
            val y = yearAfterMonth ?: dueDate?.let { d -> if (h.second <= d.monthValue) d.year else d.year - 1 } ?: java.time.YearMonth.now().year
            runCatching { java.time.YearMonth.of(y, h.second).toString() }.getOrNull()
        }

        val ps = ParsedStatement(statementAmount, minimum, dueDate?.toString(), month, points)
        return if (ps.nothing) null else ps
    }

    /** True for debit-card messages (only credit cards are imported). */
    fun isDebit(body: String): Boolean {
        val l = body.lowercase()
        val credit = l.contains("credit") || l.contains("ائتمان") || l.contains("كريديت")
        val debit = Regex("\\bdebit\\b").containsMatchIn(l) || l.contains("ديبت") ||
            l.contains("بطاقة الخصم") || l.contains("كارت الخصم")
        return debit && !credit
    }

    /** Amount in a message, even when it has no spending word (used by taught rules). */
    fun amountOf(body: String): Double? {
        val text = westernDigits(body.trim())
        val t = amountRegexes.mapNotNull { it.find(text) }.minByOrNull { it.range.first }?.groupValues?.get(1) ?: return null
        return t.replace(",", "").toDoubleOrNull()?.takeIf { it > 0 }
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

data class SkippedMsg(val text: String, val reason: String)

data class ImportStats(
    val scanned: Int = 0,
    val added: Int = 0,
    val duplicate: Int = 0,
    val unparsed: Int = 0,
    val ignored: Int = 0,
    val otherSenders: Int = 0,
    val creditAdded: Int = 0,
    val debitAdded: Int = 0,
    val depositAdded: Int = 0,
    val skipped: List<SkippedMsg> = emptyList(),
    val warnings: List<SkippedMsg> = emptyList(),
    val addedAmounts: List<Double> = emptyList()
) {
    fun describe(days: Int): String =
        if (scanned == 0) {
            "No messages from the selected senders in the last $days days" +
                (if (otherSenders > 0) " ($otherSenders messages from other senders were skipped)" else "") +
                ". Check the sender-to-card choices."
        } else summary()

    fun summary(): String =
        "Scanned $scanned messages: $creditAdded credit, $debitAdded debit, $depositAdded deposits added, $duplicate duplicates skipped, " +
            "${unparsed + ignored} skipped." +
            (if (addedAmounts.isNotEmpty()) " ${Analytics.unusualCount(addedAmounts)} unusually large." else "")
}

object SmsImporter {
    enum class Result { ADDED, ADDED_DEBIT, ADDED_DEPOSIT, DUPLICATE, UNPARSED, IGNORED, NO_CARD, ADDED_UNSURE, DELETED, STATEMENT }

    /** One bank message on its way in: where it came from and how to recognise it again. */
    data class Src(val channel: Char, val key: String, val body: String, val date: String, val keepText: Boolean) {
        val text: String? get() = if (keepText) body else null
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** A card's smsSender can hold several senders separated by commas. */
    fun senderList(card: Card): List<String> =
        card.smsSender.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun senderMatches(entries: List<String>, sender: String): Boolean {
        val n = norm(sender)
        if (n.isEmpty()) return false
        return entries.any { entry ->
            val cs = norm(entry)
            cs.isNotEmpty() && (n == cs || (cs.length >= 3 && n.contains(cs)))
        }
    }

    /** Cards whose sender list contains this sender (exact match, or a typed name inside the sender). */
    fun matchCards(cards: List<Card>, sender: String): List<Card> = cards.filter { senderMatches(senderList(it), sender) }

    fun matchDebit(cards: List<DebitCard>, sender: String): List<DebitCard> =
        cards.filter { senderMatches(it.smsSender.orEmpty().split(",").map { s -> s.trim() }.filter { s -> s.isNotEmpty() }, sender) }

    /** The tick on the SMS senders screen. Absent means on, so an existing setup keeps importing. */
    fun senderOff(ctx: Context, sender: String): Boolean = Prefs.smsOff(ctx).contains(Sources.sms(sender))

    private fun skipResult(body: String): Result {
        val lower = body.lowercase()
        return if (SmsParser.ignoreWords.any { lower.contains(it) }) Result.IGNORED else Result.UNPARSED
    }

    private fun reasonOf(r: Result, body: String): String = when (r) {
        Result.IGNORED -> "OTP, refund, payment or deposit that is not used"
        Result.UNPARSED -> "No amount or no spending word found"
        Result.NO_CARD -> "Sender is not linked to a card"
        Result.DELETED -> "You deleted this entry earlier - left alone"
        Result.STATEMENT -> "Statement saved on the card, not added as a purchase"
        else -> ""
    }

    /** Puts the statement on the card: each field the message carried replaces the one before it. */
    private fun Card.withStatement(st: ParsedStatement): Card = copy(
        statementAmount = st.amount ?: statementAmount,
        statementMinimum = st.minimum ?: statementMinimum,
        statementDue = st.due ?: statementDue,
        statementMonth = st.month ?: statementMonth,
        rewardPoints = st.points ?: rewardPoints
    )

    private fun dateOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    private fun Result.countsAsAdded() =
        this == Result.ADDED || this == Result.ADDED_UNSURE || this == Result.ADDED_DEBIT || this == Result.ADDED_DEPOSIT

    private fun bump(ctx: Context, channel: String, r: Result) {
        Prefs.bumpCounts(
            ctx, channel, 1,
            if (r.countsAsAdded()) 1 else 0,
            if (r == Result.UNPARSED || r == Result.NO_CARD) 1 else 0
        )
    }

    /**
     * The same charge arriving on the other channel: needs amount, card, kind, a merchant that
     * agrees and a date within a day. Anything unknown means "not proven" and the row is kept.
     */
    private suspend fun crossDuplicate(db: AppDatabase, f: TxFacts): Boolean {
        val dates = Dedupe.datesAround(f.date)
        val rows = mutableListOf<TxFacts>()
        db.purchaseDao().byAmountDates(f.amount, dates).forEach {
            rows += TxFacts(it.amount, it.purchaseDate, it.description, "C:" + it.cardId, "CREDIT", Dedupe.channelOf(it.smsKey))
        }
        db.expenseDao().byAmountDates(f.amount, dates).forEach {
            rows += TxFacts(it.amount, it.date, it.merchant, it.debitCardId?.let { id -> "D:$id" }, it.type, Dedupe.channelOf(it.smsKey))
        }
        db.debitDao().depositsByAmountDates(f.amount, dates).forEach {
            rows += TxFacts(it.amount, it.date, it.label, "D:" + it.cardId, "DEPOSIT", Dedupe.channelOf(it.smsKey))
        }
        db.transferDao().byAmountDates(f.amount, dates).forEach {
            rows += TxFacts(it.amount, it.date, it.note, it.fromRef, "TRANSFER", Dedupe.channelOf(it.smsKey))
        }
        return rows.any { Dedupe.sameCharge(it, f) }
    }

    /** Deleted forever, on either channel: the message key itself, or the charge's own signature. */
    private suspend fun deletedAlready(db: AppDatabase, f: TxFacts, key: String): Boolean {
        val dao = db.deletedSmsDao()
        if (dao.has(key) > 0) return true
        val dates = Dedupe.datesAround(f.date).toSet()
        return dao.all().any { it.startsWith("C|") && Dedupe.sigMatches(it, f, dates) }
    }

    private suspend fun insertDebitExpense(ctx: Context, db: AppDatabase, debitCardId: Int?, parsed: ParsedTx, s: Src): Result {
        val desc = parsed.merchant ?: if (s.channel == 'N') "Purchase" else "SMS purchase"
        val facts = TxFacts(parsed.amount, s.date, desc, debitCardId?.let { "D:$it" }, "DEBIT", s.channel)
        if (deletedAlready(db, facts, s.key)) return Result.DELETED
        if (crossDuplicate(db, facts)) return Result.DUPLICATE
        val ed = db.expenseDao()
        // A row typed by hand carries no message key: adopt it instead of adding a second one.
        val keyless = ed.similar(parsed.amount, s.date, desc).firstOrNull { it.smsKey == null }
        if (keyless != null) {
            ed.update(keyless.copy(smsKey = s.key, smsBody = s.text))
            return Result.DUPLICATE
        }
        val id = ed.insertIgnore(Expense(amount = parsed.amount, date = s.date, merchant = desc, category = Prefs.categoryFor(ctx, desc), type = "DEBIT", smsKey = s.key, debitCardId = debitCardId, smsBody = s.text))
        return if (id == -1L) Result.DUPLICATE else Result.ADDED_DEBIT
    }

    private suspend fun insertDeposit(db: AppDatabase, card: DebitCard, parsed: ParsedTx, s: Src): Result {
        val facts = TxFacts(parsed.amount, s.date, if (s.channel == 'N') "Deposit" else "SMS deposit", "D:" + card.id, "DEPOSIT", s.channel)
        if (deletedAlready(db, facts, s.key)) return Result.DELETED
        if (crossDuplicate(db, facts)) return Result.DUPLICATE
        val id = db.debitDao().insertDeposit(DebitDeposit(cardId = card.id, amount = parsed.amount, date = s.date, label = if (s.channel == 'N') "Deposit" else "SMS deposit", smsKey = s.key, smsBody = s.text))
        return if (id == -1L) Result.DUPLICATE else Result.ADDED_DEPOSIT
    }

    /** Cash withdrawals at a machine (ATM or BNA) move money from the card to cash. */
    fun isAtm(body: String, merchant: String?): Boolean =
        Regex("\\bATM\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) || (merchant?.trim()?.startsWith("BNA", ignoreCase = true) == true)

    private suspend fun insertAtmTransfer(db: AppDatabase, card: DebitCard, parsed: ParsedTx, s: Src): Result {
        val desc = parsed.merchant ?: "ATM"
        val facts = TxFacts(parsed.amount, s.date, "ATM " + desc, "D:" + card.id, "TRANSFER", s.channel)
        if (deletedAlready(db, facts, s.key)) return Result.DELETED
        if (crossDuplicate(db, facts)) return Result.DUPLICATE
        val id = db.transferDao().insert(Transfer(fromRef = "D:" + card.id, toRef = "CASH", amount = parsed.amount, date = s.date, note = "ATM " + desc, smsKey = s.key, smsBody = s.text))
        return if (id == -1L) Result.DUPLICATE else Result.ADDED_DEBIT
    }

    /** A taught Transfer / Cash deposit / Card payment: money moves between accounts, it is never an expense. */
    private suspend fun insertMove(db: AppDatabase, plan: RulePlan.Move, s: Src): Result {
        val cardRef = if (plan.fromRef.startsWith("D:") || plan.fromRef.startsWith("C:")) plan.fromRef else plan.toRef
        val facts = TxFacts(plan.amount, s.date, plan.note, cardRef, "TRANSFER", s.channel)
        if (deletedAlready(db, facts, s.key)) return Result.DELETED
        if (crossDuplicate(db, facts)) return Result.DUPLICATE
        val id = db.transferDao().insert(Transfer(fromRef = plan.fromRef, toRef = plan.toRef, amount = plan.amount, date = s.date, note = plan.note, smsKey = s.key, smsBody = s.text))
        return if (id == -1L) Result.DUPLICATE else Result.ADDED_DEBIT
    }

    /** Message goes to this debit card: a purchase becomes a debit expense, money in becomes a deposit. */
    private suspend fun toDebitCard(ctx: Context, db: AppDatabase, card: DebitCard, rule: RuleKind?, s: Src): Result {
        val body = s.body
        if (rule == RuleKind.IGNORE || rule == RuleKind.REFUND || rule == RuleKind.REVERSAL) return Result.IGNORED
        val amt = SmsParser.amountOf(body)
        val l4 = SmsParser.last4Of(body)
        when (val plan = RulePlans.planFor(rule, body, "D:" + card.id)) {
            is RulePlan.Skip -> return Result.IGNORED
            is RulePlan.Fee -> return insertDebitExpense(ctx, db, card.id, ParsedTx(plan.amount, plan.merchant, l4), s)
            is RulePlan.Move -> return insertMove(db, plan, s)
            null -> {}
        }
        if (amt != null && rule == RuleKind.ATM) return insertAtmTransfer(db, card, ParsedTx(amt, SmsParser.parse(body)?.merchant, l4), s)
        if (amt != null && rule == RuleKind.DEPOSIT) return if (card.depositsAdd) insertDeposit(db, card, ParsedTx(amt, null, l4), s) else Result.IGNORED
        val parsed = SmsParser.parse(body) ?: if (amt != null && rule == RuleKind.EXPENSE) ParsedTx(amt, null, l4) else null
        val r = if (parsed != null && isAtm(body, parsed.merchant)) insertAtmTransfer(db, card, parsed, s)
        else if (parsed != null) insertDebitExpense(ctx, db, card.id, parsed, s) else {
            val dep = SmsParser.parseDeposit(body)
            if (dep != null) (if (card.depositsAdd) insertDeposit(db, card, dep, s) else Result.IGNORED) else skipResult(body)
        }
        return r
    }

    /** Sets the card's balance to the one the bank wrote in its message. */
    private suspend fun syncBalance(db: AppDatabase, cardId: Int, balance: Double) {
        val c = db.debitDao().all().firstOrNull { it.id == cardId } ?: return
        val cur = debitBalanceOf(c, db.debitDao().allDeposits(), db.expenseDao().all(), db.transferDao().all())
        db.debitDao().update(c.copy(startBalance = c.startBalance + (balance - cur)))
    }

    private suspend fun insertCredit(ctx: Context, db: AppDatabase, card: Card, parsed: ParsedTx, s: Src): Result {
        val desc = parsed.merchant ?: if (s.channel == 'N') "Purchase" else "SMS purchase"
        val facts = TxFacts(parsed.amount, s.date, desc, "C:" + card.id, "CREDIT", s.channel)
        if (deletedAlready(db, facts, s.key)) return Result.DELETED
        if (crossDuplicate(db, facts)) return Result.DUPLICATE
        // A row typed by hand carries no message key: adopt it instead of adding a second one.
        val keyless = db.purchaseDao().similar(parsed.amount, s.date, desc).firstOrNull { it.smsKey == null }
        if (keyless != null) {
            db.purchaseDao().update(keyless.copy(smsKey = s.key, smsBody = s.text))
            return Result.DUPLICATE
        }
        val cat = Prefs.categoryFor(ctx, desc)
        val id = db.purchaseDao().insertIgnore(
            Purchase(cardId = card.id, amount = parsed.amount, purchaseDate = s.date, description = desc, category = cat, smsKey = s.key, smsBody = s.text)
        )
        return if (id == -1L) Result.DUPLICATE else Result.ADDED
    }

    /** Live/bulk path: the card (credit or debit) is found from the sender and the last 4 digits.
     *  Debit wins whenever the message's last 4 belong to any debit card, or the text says debit - a debit SMS never lands on credit. */
    suspend fun handle(ctx: Context, sender: String, body: String, millis: Long, live: Boolean = false): Result {
        val db = AppDatabase.get(ctx)
        val r = handleInner(ctx, db, sender, body, millis, live)
        bump(ctx, "sms", r)
        return r
    }

    private suspend fun handleInner(ctx: Context, db: AppDatabase, sender: String, body: String, millis: Long, live: Boolean): Result {
        if (senderOff(ctx, sender)) return Result.IGNORED
        val credit = matchCards(db.cardDao().all(), sender)
        val allDebits = db.debitDao().all()
        val debits = matchDebit(allDebits, sender)
        if (credit.isEmpty() && debits.isEmpty()) return Result.NO_CARD
        // A statement is saved on the card and never becomes a purchase. Digits that belong to a
        // debit card still win, so a debit statement never lands on a credit card.
        val stL4 = SmsParser.statementLast4Of(body)
        if (credit.isNotEmpty() && allDebits.none { stL4 != null && it.last4 == stL4 }) {
            val stmt = SmsParser.parseStatement(body)
            if (stmt != null) {
                val stmtCard = credit.firstOrNull { stL4 != null && it.last4 == stL4 }
                    ?: credit.firstOrNull { it.last4 == null } ?: credit.first()
                if (live && !stmtCard.autoImport) return Result.IGNORED
                db.cardDao().update(stmtCard.withStatement(stmt))
                return Result.STATEMENT
            }
        }
        val rule = SmsRules.match(ctx, body, Sources.sms(sender))
        if (rule == RuleKind.IGNORE || rule == RuleKind.REFUND || rule == RuleKind.REVERSAL) return Result.IGNORED
        val l4 = SmsParser.last4Of(body)
        val parsed = if (rule == RuleKind.FEE) SmsParser.amountOf(body)?.let { ParsedTx(it, RulePlans.FEE_NAME, l4, SmsParser.isDebit(body)) }
            else SmsParser.parse(body) ?: if (rule == RuleKind.EXPENSE) SmsParser.amountOf(body)?.let { ParsedTx(it, null, l4) } else null
        val wordDebit = rule in RulePlans.DEBIT_ONLY || (parsed?.debit ?: SmsParser.isDebit(body))
        // Digits win: a debit card that owns the last 4 takes the message even when its sender field is empty.
        val debitByL4 = debits.firstOrNull { l4 != null && it.last4 == l4 }
            ?: allDebits.firstOrNull { l4 != null && it.last4 == l4 }
        val creditByL4 = credit.firstOrNull { l4 != null && it.last4 == l4 }
        val toDebit: DebitCard? = when {
            debitByL4 != null -> debitByL4
            creditByL4 != null -> null
            wordDebit && debits.isNotEmpty() -> debits.first()
            wordDebit && allDebits.size == 1 -> allDebits.first()
            wordDebit -> return Result.IGNORED   // debit words but several debit cards and no digits: skip, never credit
            credit.isEmpty() -> debits.first()
            else -> null
        }
        val s = Src('S', Dedupe.replaySmsKey(sender, body, dateOf(millis)), body, dateOf(millis), true)
        if (toDebit != null) {
            if (live && !toDebit.autoImport) return Result.IGNORED
            val r = toDebitCard(ctx, db, toDebit, rule, s)
            val bal = SmsParser.balanceOf(body)
            if (bal != null && (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT)) syncBalance(db, toDebit.id, bal)
            return r
        }
        if (parsed == null) return skipResult(body)
        // Several cards from the same sender: pick by last 4 digits when the message has them.
        val card = creditByL4 ?: credit.firstOrNull { it.last4 == null } ?: credit.first()
        if (live && !card.autoImport) return Result.IGNORED
        val r = insertCredit(ctx, db, card, parsed, s)
        // No digits and no debit words while a debit card shares this sender: added on credit, but flag it in the report.
        val unsure = r == Result.ADDED && l4 == null && !wordDebit && debits.isNotEmpty()
        return if (unsure) Result.ADDED_UNSURE else r
    }

    /** A notification from a ticked app: the card comes from the app's own mapping, never from the text. */
    suspend fun handleNotification(ctx: Context, pkg: String, notifKey: String, body: String, millis: Long): Result {
        val db = AppDatabase.get(ctx)
        val date = dateOf(millis)
        val s = Src('N', Dedupe.replayNotifKey(pkg, notifKey, body, date), body, date, false)
        val cardRef = Prefs.notifCards(ctx)[pkg]
        val r = if (cardRef == null) Result.NO_CARD else {
            val rule = SmsRules.match(ctx, body, Sources.app(pkg))
            if (rule == RuleKind.IGNORE || rule == RuleKind.REFUND || rule == RuleKind.REVERSAL) Result.IGNORED
            else {
                val l4 = SmsParser.last4Of(body)
                val byDigits = l4?.let { digits ->
                    db.cardDao().all().firstOrNull { it.last4 == digits }?.let { "C:" + it.id }
                        ?: db.debitDao().all().firstOrNull { it.last4 == digits }?.let { "D:" + it.id }
                }
                // Digits in the text that point at another card: skip rather than book it on the wrong one.
                if (byDigits != null && byDigits != cardRef) Result.IGNORED
                else writeToCard(ctx, db, cardRef, rule, body, l4, s)
            }
        }
        bump(ctx, "notif", r)
        return r
    }

    /** Writes a message onto one known card, credit or debit. */
    private suspend fun writeToCard(ctx: Context, db: AppDatabase, cardRef: String, rule: RuleKind?, body: String, l4: String?, s: Src): Result {
        val amt = SmsParser.amountOf(body)
        when (val plan = RulePlans.planFor(rule, body, cardRef)) {
            is RulePlan.Skip -> return Result.IGNORED
            is RulePlan.Fee -> return if (cardRef.startsWith("D:")) {
                val c = db.debitDao().all().firstOrNull { "D:" + it.id == cardRef } ?: return Result.NO_CARD
                insertDebitExpense(ctx, db, c.id, ParsedTx(plan.amount, plan.merchant, l4), s)
            } else {
                val c = db.cardDao().all().firstOrNull { "C:" + it.id == cardRef } ?: return Result.NO_CARD
                insertCredit(ctx, db, c, ParsedTx(plan.amount, plan.merchant, l4), s)
            }
            is RulePlan.Move -> return insertMove(db, plan, s)
            null -> {}
        }
        if (cardRef.startsWith("D:")) {
            val card = db.debitDao().all().firstOrNull { "D:" + it.id == cardRef } ?: return Result.NO_CARD
            if (amt != null && rule == RuleKind.ATM) return insertAtmTransfer(db, card, ParsedTx(amt, SmsParser.parse(body)?.merchant, l4), s)
            if (amt != null && rule == RuleKind.DEPOSIT) return if (card.depositsAdd) insertDeposit(db, card, ParsedTx(amt, null, l4), s) else Result.IGNORED
            val parsed = SmsParser.parse(body) ?: if (amt != null && rule == RuleKind.EXPENSE) ParsedTx(amt, null, l4) else null
            val r = when {
                parsed == null -> {
                    val dep = SmsParser.parseDeposit(body)
                    if (dep != null && card.depositsAdd) insertDeposit(db, card, dep, s) else skipResult(body)
                }
                isAtm(body, parsed.merchant) -> insertAtmTransfer(db, card, parsed, s)
                else -> insertDebitExpense(ctx, db, card.id, parsed, s)
            }
            val bal = SmsParser.balanceOf(body)
            if (bal != null && (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT)) syncBalance(db, card.id, bal)
            return r
        }
        val card = db.cardDao().all().firstOrNull { "C:" + it.id == cardRef } ?: return Result.NO_CARD
        val parsed = SmsParser.parse(body) ?: if (amt != null && rule == RuleKind.EXPENSE) ParsedTx(amt, null, l4) else null
        return if (parsed == null) skipResult(body) else insertCredit(ctx, db, card, parsed, s)
    }

    private fun ImportStats.with(r: Result, text: String): ImportStats {
        val sk = if (r == Result.UNPARSED || r == Result.IGNORED || r == Result.NO_CARD || r == Result.DELETED) skipped + SkippedMsg(text.take(120), reasonOf(r, text)) else skipped
        val wn = if (r == Result.ADDED_UNSURE) warnings + SkippedMsg(text.take(120), "No card digits in the message - saved on credit") else warnings
        val amtAdded = if (r.countsAsAdded())
            SmsParser.amountOf(text)?.let { addedAmounts + it } ?: addedAmounts else addedAmounts
        return when (r) {
            Result.ADDED_UNSURE -> copy(scanned = scanned + 1, added = added + 1, creditAdded = creditAdded + 1, warnings = wn, addedAmounts = amtAdded)
            Result.ADDED -> copy(scanned = scanned + 1, added = added + 1, creditAdded = creditAdded + 1, addedAmounts = amtAdded)
            Result.ADDED_DEBIT -> copy(scanned = scanned + 1, added = added + 1, debitAdded = debitAdded + 1, addedAmounts = amtAdded)
            Result.ADDED_DEPOSIT -> copy(scanned = scanned + 1, added = added + 1, depositAdded = depositAdded + 1, addedAmounts = amtAdded)
            Result.DUPLICATE -> copy(scanned = scanned + 1, duplicate = duplicate + 1)
            Result.UNPARSED -> copy(scanned = scanned + 1, unparsed = unparsed + 1, skipped = sk)
            Result.IGNORED -> copy(scanned = scanned + 1, ignored = ignored + 1, skipped = sk)
            Result.DELETED -> copy(scanned = scanned + 1, ignored = ignored + 1, skipped = sk)
            Result.STATEMENT -> copy(scanned = scanned + 1)
            Result.NO_CARD -> copy(otherSenders = otherSenders + 1)
        }
    }

    /** Manual path: the user picked the messages and the card. His pick wins over the sender switch. */
    suspend fun importMessages(ctx: Context, card: Card, msgs: List<SmsMsg>): ImportStats {
        val db = AppDatabase.get(ctx)
        var st = ImportStats()
        for (m in msgs) {
            val s = Src('S', Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date)), m.body, dateOf(m.date), true)
            val stmt = SmsParser.parseStatement(m.body)
            if (stmt != null) {
                db.cardDao().update(card.withStatement(stmt))
                st = st.with(Result.STATEMENT, m.body)
                continue
            }
            val parsed = SmsParser.parse(m.body)
            val r = if (parsed == null) skipResult(m.body) else insertCredit(ctx, db, card, parsed, s)
            st = st.with(r, m.body)
        }
        return st
    }

    /** Manual debit path: the user picked the messages and the debit card. */
    suspend fun importMessagesDebit(ctx: Context, card: DebitCard, msgs: List<SmsMsg>): ImportStats {
        val db = AppDatabase.get(ctx)
        var st = ImportStats()
        var lastBal: Double? = null
        for (m in msgs) {
            val l4 = SmsParser.last4Of(m.body)
            if (l4 != null && card.last4 != null && l4 != card.last4) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Other card ending $l4"))
                continue
            }
            val s = Src('S', Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date)), m.body, dateOf(m.date), true)
            val rule = SmsRules.match(ctx, m.body, Sources.sms(m.address))
            val r = toDebitCard(ctx, db, card, rule, s)
            if (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT || r == Result.DUPLICATE) SmsParser.balanceOf(m.body)?.let { lastBal = it }
            st = st.with(r, m.body)
        }
        lastBal?.let { syncBalance(db, card.id, it) }
        return st
    }

    /** Import for one debit card: messages from its sender whose last 4 digits match (or have none). */
    suspend fun importDebitCard(ctx: Context, card: DebitCard, days: Int): ImportStats {
        val db = AppDatabase.get(ctx)
        var st = ImportStats()
        val entries = card.smsSender.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        var lastBal: Double? = null
        for (m in readInbox(ctx, days)) {
            if (!senderMatches(entries, m.address)) { st = st.copy(otherSenders = st.otherSenders + 1); continue }
            if (senderOff(ctx, m.address)) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Sender switched off"))
                continue
            }
            val l4 = SmsParser.last4Of(m.body)
            if (l4 != null && card.last4 != null && l4 != card.last4) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Other card ending $l4"))
                continue
            }
            val s = Src('S', Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date)), m.body, dateOf(m.date), true)
            val rule = SmsRules.match(ctx, m.body, Sources.sms(m.address))
            val r = toDebitCard(ctx, db, card, rule, s)
            if (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT || r == Result.DUPLICATE) SmsParser.balanceOf(m.body)?.let { lastBal = it }
            st = st.with(r, m.body)
        }
        lastBal?.let { syncBalance(db, card.id, it) }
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

    /** Latest messages from every sender, newest first (for picking a message to teach). */
    fun recentMessages(ctx: Context, days: Int = 90): List<SmsMsg> =
        readInbox(ctx, days).sortedByDescending { it.date }.take(300)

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

    /** Imports inbox messages of the last [days] days from senders that are mapped to a card (credit or debit). */
    suspend fun importInbox(ctx: Context, days: Int = 30): ImportStats {
        var st = ImportStats()
        for (m in readInbox(ctx, days)) st = st.with(handle(ctx, m.address, m.body, m.date), m.body)
        return st
    }

    /** Debit-only bulk import: only senders assigned to debit cards, never touches credit; messages ending in a credit card's last 4 are left out. */
    suspend fun importInboxDebit(ctx: Context, days: Int = 30): ImportStats {
        val db = AppDatabase.get(ctx)
        val credits = db.cardDao().all()
        val debits = db.debitDao().all()
        var st = ImportStats()
        val lastBal = mutableMapOf<Int, Double>()
        for (m in readInbox(ctx, days)) {
            val matched = matchDebit(debits, m.address)
            if (matched.isEmpty()) { st = st.copy(otherSenders = st.otherSenders + 1); continue }
            if (senderOff(ctx, m.address)) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Sender switched off"))
                continue
            }
            val l4 = SmsParser.last4Of(m.body)
            val card: DebitCard? = if (l4 == null) matched.first()
            else matched.firstOrNull { it.last4 == l4 } ?: matched.firstOrNull { it.last4 == null }
            if (card == null || (l4 != null && card.last4 == null && credits.any { it.last4 == l4 })) {
                val why = if (credits.any { it.last4 == l4 }) "Belongs to a credit card ending $l4" else "Other card ending $l4"
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), why))
                continue
            }
            val s = Src('S', Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date)), m.body, dateOf(m.date), true)
            val rule = SmsRules.match(ctx, m.body, Sources.sms(m.address))
            val r = toDebitCard(ctx, db, card, rule, s)
            if (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT || r == Result.DUPLICATE) SmsParser.balanceOf(m.body)?.let { lastBal[card.id] = it }
            st = st.with(r, m.body)
        }
        lastBal.forEach { (id, b) -> syncBalance(db, id, b) }
        return st
    }

    /** Credit-only bulk import: messages that belong to a debit card (its last 4, or debit words on a debit sender) are left out. */
    suspend fun importInboxCredit(ctx: Context, days: Int = 30): ImportStats {
        val db = AppDatabase.get(ctx)
        val debits = db.debitDao().all()
        var st = ImportStats()
        for (m in readInbox(ctx, days)) {
            if (senderOff(ctx, m.address)) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Sender switched off"))
                continue
            }
            val l4 = SmsParser.last4Of(m.body)
            val toDebit = (l4 != null && debits.any { it.last4 == l4 }) ||
                (l4 == null && SmsParser.isDebit(m.body) && matchDebit(debits, m.address).isNotEmpty())
            if (toDebit) {
                st = st.copy(scanned = st.scanned + 1, ignored = st.ignored + 1, skipped = st.skipped + SkippedMsg(m.body.take(120), "Belongs to a debit card"))
                continue
            }
            st = st.with(handle(ctx, m.address, m.body, m.date), m.body)
        }
        return st
    }

    /**
     * One-time repair for imports made before 9.4: credit purchases whose SMS belongs to a debit card
     * move to the Trash (reversible) and the message is imported onto that debit card (deduped by its SMS key).
     * Returns (moved to trash, imported to debit), or null when no SMS could be read at all.
     */
    suspend fun repairCreditDebit(ctx: Context, days: Int = 370): Pair<Int, Int>? {
        val db = AppDatabase.get(ctx)
        val inbox = readInbox(ctx, days)
        if (inbox.isEmpty()) return null
        val allDebits = db.debitDao().all()
        if (allDebits.isEmpty()) return 0 to 0
        var moved = 0
        var imported = 0
        for (m in inbox) {
            val l4 = SmsParser.last4Of(m.body)
            val wordDebit = SmsParser.isDebit(m.body)
            val byL4 = allDebits.firstOrNull { l4 != null && it.last4 == l4 }
            val byWord = if (wordDebit) matchDebit(allDebits, m.address).firstOrNull() ?: allDebits.singleOrNull() else null
            val target = byL4 ?: byWord ?: continue
            val key = Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date))
            if (db.deletedSmsDao().has(key) > 0) continue
            val wrong = db.purchaseDao().byKey(key)
            if (wrong.isEmpty()) continue
            wrong.forEach { db.purchaseDao().update(it.copy(deletedAt = System.currentTimeMillis())); moved++ }
            val s = Src('S', key, m.body, dateOf(m.date), true)
            val rule = SmsRules.match(ctx, m.body, Sources.sms(m.address))
            val r = toDebitCard(ctx, db, target, rule, s)
            if (r == Result.ADDED_DEBIT || r == Result.ADDED_DEPOSIT) imported++
        }
        return moved to imported
    }

    /** Finds the original text of an SMS already on the phone by its stored key (for rows imported before the text was saved). */
    fun findBodyByKey(ctx: Context, key: String, days: Int = 370): String? {
        for (m in readInbox(ctx, days)) if (Dedupe.replaySmsKey(m.address, m.body, dateOf(m.date)) == key) return m.body
        return null
    }
}
