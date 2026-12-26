package com.example.cardtracker

import java.time.LocalDate
import java.time.YearMonth

data class CardSummary(
    val card: Card,
    val remaining: Double,          // everything still owed (counts against the limit)
    val available: Double,          // limit - remaining
    val dueDate: LocalDate?,        // nearest unpaid pay date
    val dueAmount: Double,          // what to pay on dueDate
    val dueItems: List<Purchase>,   // purchases that have an installment due on dueDate
    val overdue: Boolean,
    val overridden: Boolean = false,  // dueDate was changed by hand on the card
    val owedDefault: Double = 0.0,    // owed calculated from purchases
    val owedOverridden: Boolean = false
)

object Calculator {

    /** Amount paid each month for this purchase (the full amount when it is not an installment). */
    fun installmentOf(p: Purchase): Double {
        val m = p.months.coerceAtLeast(1)
        return if (m > 1) (p.installmentAmount ?: (p.amount / m)) else p.amount
    }

    /**
     * Amounts of the installments that are still unpaid (index 0 = next one),
     * after taking off refunds. A refund is taken from the last installments first.
     * A refund bigger than what is still unpaid has no effect on future payments.
     */
    fun unpaidAmounts(p: Purchase): List<Double> {
        val m = p.months.coerceAtLeast(1)
        val count = (m - p.paidInstallments).coerceAtLeast(0)
        val amounts = MutableList(count) { installmentOf(p) }
        var refund = p.refunded.coerceAtLeast(0.0)
        var i = amounts.size - 1
        while (refund > 0.0 && i >= 0) {
            val take = minOf(refund, amounts[i])
            amounts[i] = amounts[i] - take
            refund -= take
            i--
        }
        return amounts
    }

    private fun startOf(card: Card, ym: YearMonth): LocalDate =
        ym.atDay(minOf(card.cycleStartDay, ym.lengthOfMonth()))

    /** Last day of the statement period that contains [d]. */
    fun statementClose(card: Card, d: LocalDate): LocalDate {
        val ym = YearMonth.from(d)
        val thisStart = startOf(card, ym)
        val start = if (!d.isBefore(thisStart)) thisStart else startOf(card, ym.minusMonths(1))
        val nextStart = startOf(card, YearMonth.from(start).plusMonths(1))
        return nextStart.minusDays(1)
    }

    /** First pay day that comes after the statement closes. */
    fun firstPayDate(card: Card, d: LocalDate): LocalDate {
        val close = statementClose(card, d)
        val ym = YearMonth.from(close)
        var pay = ym.atDay(minOf(card.lastPayDay, ym.lengthOfMonth()))
        if (!pay.isAfter(close)) {
            val next = ym.plusMonths(1)
            pay = next.atDay(minOf(card.lastPayDay, next.lengthOfMonth()))
        }
        return pay
    }

    /**
     * Credit left on the card after a payment. netDue already has the card's existing credit taken
     * off it, so that credit is spent by this payment and only the rest of the overpayment is new.
     */
    fun creditAfterPayment(amount: Double, netDue: Double, prepaid: Double): Double =
        ((amount - netDue) - prepaid).coerceAtLeast(0.0)

    /** A statement date that puts the purchase in the next statement, so its pay date moves one month on. */
    fun nextStatementDate(card: Card, d: LocalDate): LocalDate = statementClose(card, d).plusDays(1)

    /** Statement date if set, otherwise purchase date. */
    fun effectiveDate(p: Purchase): LocalDate =
        LocalDate.parse(p.settlementDate ?: p.purchaseDate)

    /** Pay date of installment number [k] (0 = first). Each one is a month after the previous. */
    fun installmentPayDate(card: Card, p: Purchase, k: Int): LocalDate {
        val first = firstPayDate(card, effectiveDate(p))
        val ym = YearMonth.from(first).plusMonths(k.toLong())
        return ym.atDay(minOf(card.lastPayDay, ym.lengthOfMonth()))
    }

    private data class Due(val purchase: Purchase, val date: LocalDate, val amount: Double)

    fun summarize(card: Card, purchases: List<Purchase>, today: LocalDate): CardSummary {
        val mine = purchases.filter { it.cardId == card.id }

        // every unpaid installment (that is still above zero after refunds) with its pay date
        val unpaid = mine.flatMap { p ->
            unpaidAmounts(p).mapIndexedNotNull { j, amt ->
                if (amt > 0.000001) Due(p, installmentPayDate(card, p, p.paidInstallments + j), amt) else null
            }
        }

        val computed = unpaid.sumOf { it.amount }
        // Money paid ahead (overpayment) offsets what is still owed until it is used up.
        val remaining = (card.owedOverride ?: computed).let { if (card.owedOverride != null) it else (it - card.prepaid).coerceAtLeast(0.0) }

        val dueDate = unpaid.minOfOrNull { it.date }
        val dueNow = unpaid.filter { it.date == dueDate }
        val manual = card.dueOverride?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
        val shownDue = if (dueDate != null && manual != null) manual else dueDate

        return CardSummary(
            card = card,
            remaining = remaining,
            available = card.creditLimit - remaining,
            dueDate = shownDue,
            dueAmount = (dueNow.sumOf { it.amount } - card.prepaid).coerceAtLeast(0.0),
            dueItems = dueNow.map { it.purchase }.distinct(),
            overdue = shownDue != null && shownDue.isBefore(today),
            overridden = shownDue != dueDate,
            owedDefault = (computed - card.prepaid).coerceAtLeast(0.0),
            owedOverridden = card.owedOverride != null
        )
    }

    data class MonthRow(val date: LocalDate, val amount: Double, val paid: Boolean)

    /** Effective order key of a purchase: manual drag rank when set, else date + same-day order. */
    fun pEff(p: Purchase): Double = if (p.rank != 0.0) p.rank else runCatching {
        LocalDate.parse(p.purchaseDate).toEpochDay().toDouble() + p.manualOrder * 1e-3 + p.id * 1e-7
    }.getOrDefault(0.0)
    data class Entry(val p: Purchase, val k: Int, val amount: Double, val paid: Boolean)
    data class Group(val key: String, val title: String, val entries: List<Entry>, val allPaid: Boolean)

    /** Debt per pay date. Unpaid by default; paid history optional. */
    fun monthly(card: Card, purchases: List<Purchase>, includePaid: Boolean): List<MonthRow> {
        val rows = mutableListOf<MonthRow>()
        purchases.filter { it.cardId == card.id }.forEach { p ->
            unpaidAmounts(p).forEachIndexed { j, a ->
                if (a > 0.000001) rows.add(MonthRow(installmentPayDate(card, p, p.paidInstallments + j), a, false))
            }
            if (includePaid) {
                for (k in 0 until p.paidInstallments.coerceAtMost(p.months.coerceAtLeast(1))) {
                    rows.add(MonthRow(installmentPayDate(card, p, k), installmentOf(p), true))
                }
            }
        }
        return rows.groupBy { it.date to it.paid }
            .map { (k, v) -> MonthRow(k.first, v.sumOf { it.amount }, k.second) }
            .sortedWith(compareBy({ it.date }, { it.paid }))
    }

    /** Every installment of every purchase, grouped by pay date (paid ones stay visible). */
    fun groupPurchases(card: Card, purchases: List<Purchase>): List<Group> {
        val entries = purchases.flatMap { p ->
            val m = p.months.coerceAtLeast(1)
            val paidN = p.paidInstallments.coerceIn(0, m)
            val unp = unpaidAmounts(p)
            (0 until m).map { k ->
                val paid = k < paidN
                val amt = if (paid) installmentOf(p) else unp.getOrElse(k - paidN) { 0.0 }
                Entry(p, k, amt, paid)
            }
        }
        return entries.groupBy { installmentPayDate(card, it.p, it.k) }.toSortedMap().map { (d, list) ->
            val items = list.sortedWith(compareBy({ pEff(it.p) }, { it.p.id }, { it.k }))
            val total = items.sumOf { it.amount }
            val left = items.filter { !it.paid }.sumOf { it.amount }
            // Nothing left to pay means the statement is paid, even when a zero-amount entry still
            // carries an unpaid flag; the tolerance keeps a rounding crumb from holding it open.
            val settled = left <= 0.005
            val status = when {
                settled -> " - paid"
                items.any { it.paid } -> " - remaining ${amt(left)}"
                else -> ""
            }
            Group(d.toString(), "Due $d: ${items.size} purchase" + (if (items.size == 1) "" else "s") + ", ${amt(total)}$status", items, settled)
        }
            // Unpaid statements first in pay-date order, then the settled ones, so paying one sinks it.
            .sortedWith(compareBy({ it.allPaid }, { it.key }))
    }
}
