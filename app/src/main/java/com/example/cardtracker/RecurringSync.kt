package com.example.cardtracker

import java.time.LocalDate
import java.time.YearMonth

/**
 * One-tap sync between a newly recorded expense and the recurring bill it belongs to.
 * Pure logic, no Android, so every rule here is unit tested.
 *
 * The rules, in order:
 *  - A bill is a candidate only when its name matches the expense merchant. The amount is never
 *    used to break a tie, because picking the closest amount is still a guess.
 *  - The occurrence that can be moved is the bill's own next date, and only when the expense falls
 *    in the same calendar month as that date. Nothing else about the two days matters.
 *  - Nothing is applied here. The caller shows the candidates and only an explicit pick moves one.
 */
object RecurringSync {
    data class Candidate(val recurring: Recurring, val occurrence: LocalDate, val newDate: LocalDate)

    fun norm(s: String): String = s.trim().lowercase()

    /** The expense merchant equals or contains the bill name, or the bill name contains it. */
    fun matches(expenseName: String, billName: String): Boolean {
        val a = norm(expenseName)
        val b = norm(billName)
        if (a.isBlank() || b.isBlank()) return false
        return a == b || a.contains(b) || b.contains(a)
    }

    /** One period later. A month-end day clamps to the shorter month: 31 Jan becomes 28 or 29 Feb. */
    fun shift(d: LocalDate, yearly: Boolean, steps: Long): LocalDate {
        if (yearly) return d.plusYears(steps)
        val ym = YearMonth.from(d).plusMonths(steps)
        return ym.atDay(d.dayOfMonth.coerceAtMost(ym.lengthOfMonth()))
    }

    /** Every bill this expense could belong to. Empty when nothing is a clear, current match. */
    fun candidates(expenseName: String, expenseDate: LocalDate, recurring: List<Recurring>): List<Candidate> =
        recurring.mapNotNull { r ->
            if (!matches(expenseName, r.name)) return@mapNotNull null
            val occurrence = runCatching { LocalDate.parse(r.nextDate) }.getOrNull() ?: return@mapNotNull null
            val sameMonth = YearMonth.from(expenseDate) == YearMonth.from(occurrence)
            if (!sameMonth) null else Candidate(r, occurrence, shift(occurrence, r.yearly, 1))
        }.sortedWith(compareBy({ it.occurrence }, { it.recurring.name }, { it.recurring.id }))
}
