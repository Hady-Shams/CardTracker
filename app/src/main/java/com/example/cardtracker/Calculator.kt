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
    val overdue: Boolean
)

object Calculator {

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

    /** Settlement date if set, otherwise purchase date. */
    fun effectiveDate(p: Purchase): LocalDate =
        LocalDate.parse(p.settlementDate ?: p.purchaseDate)

    /** Pay date of installment number [k] (0 = first). Each one is a month after the previous. */
    fun installmentPayDate(card: Card, p: Purchase, k: Int): LocalDate {
        val first = firstPayDate(card, effectiveDate(p))
        val ym = YearMonth.from(first).plusMonths(k.toLong())
        return ym.atDay(minOf(card.lastPayDay, ym.lengthOfMonth()))
    }

    fun summarize(card: Card, purchases: List<Purchase>, today: LocalDate): CardSummary {
        val mine = purchases.filter { it.cardId == card.id }

        val remaining = mine.sumOf {
            val m = it.months.coerceAtLeast(1)
            it.amount / m * (m - it.paidInstallments).coerceAtLeast(0)
        }

        // every unpaid installment with its pay date
        val unpaid = mine.flatMap { p ->
            val m = p.months.coerceAtLeast(1)
            (p.paidInstallments until m).map { k -> p to installmentPayDate(card, p, k) }
        }

        val dueDate = unpaid.minOfOrNull { it.second }
        val dueNow = unpaid.filter { it.second == dueDate }

        return CardSummary(
            card = card,
            remaining = remaining,
            available = card.creditLimit - remaining,
            dueDate = dueDate,
            dueAmount = dueNow.sumOf { it.first.amount / it.first.months.coerceAtLeast(1) },
            dueItems = dueNow.map { it.first },
            overdue = dueDate != null && dueDate.isBefore(today)
        )
    }
}
