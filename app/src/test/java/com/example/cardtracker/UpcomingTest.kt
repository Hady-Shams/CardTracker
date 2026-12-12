package com.example.cardtracker

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class UpcomingTest {
    private val today = LocalDate.of(2026, 12, 5)
    private val card = Card(id = 1, name = "T", cycleStartDay = 1, lastPayDay = 26, creditLimit = 1000.0)
    private val rec = Recurring(id = 1, name = "Net", amount = 300.0, yearly = false, nextDate = "2026-12-07")

    @Test fun recurringAndBillsAreSortedByDate() {
        val p = Purchase(id = 1, cardId = 1, amount = 500.0, purchaseDate = "2026-11-10", months = 1)
        val items = Upcoming.list(listOf(card), listOf(p), listOf(rec), today)
        assertTrue(items.size >= 2)
        assertEquals(items.sortedBy { it.date }, items)
        assertTrue(items.any { it.recurring && it.label == "Net" && it.date == LocalDate.of(2026, 12, 7) })
    }

    /** No 90-day horizon any more: a bill almost a year away is still listed so Later can group it. */
    @Test fun farRecurringIsKept() {
        val far = Recurring(id = 2, name = "Insurance", amount = 900.0, yearly = true, nextDate = "2027-09-01")
        val items = Upcoming.list(emptyList(), emptyList(), listOf(far), today)
        assertEquals(1, items.size)
        assertEquals(LocalDate.of(2027, 9, 1), items.first().date)
        assertTrue(Upcoming.isLater(items.first(), today))
    }

    @Test fun nothingDue() {
        assertTrue(Upcoming.list(listOf(card), emptyList(), emptyList(), today).isEmpty())
    }

    /**
     * This Month takes everything up to the end of the month, so today, this week and an overdue
     * item from last month are all in it. Later is everything after the month, and the two never overlap.
     */
    @Test fun thisMonthAndLaterCoverEverythingWithoutOverlap() {
        val mk = { d: String -> UpcomingItem(LocalDate.parse(d), "x", 1.0, true) }
        val items = listOf(
            mk("2026-11-20"), mk("2026-12-04"), mk("2026-12-05"), mk("2026-12-11"),
            mk("2026-12-12"), mk("2026-12-31"), mk("2027-01-01"), mk("2027-02-20")
        )
        val m = items.filter { Upcoming.isThisMonth(it, today) }
        val l = items.filter { Upcoming.isLater(it, today) }
        assertEquals(6, m.size)
        assertEquals(2, l.size)
        assertEquals(items.size, m.size + l.size)
        assertTrue(m.none { it.date.isAfter(LocalDate.of(2026, 12, 31)) })
        assertTrue(l.all { it.date.isAfter(LocalDate.of(2026, 12, 31)) })
    }
}
