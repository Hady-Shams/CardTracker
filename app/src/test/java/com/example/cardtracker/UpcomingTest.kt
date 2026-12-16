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

    /** The saved order wins for the rows it names; anything new follows in date order. */
    @Test fun arrangeKeepsTheSavedOrderAndPutsNewRowsLast() {
        val a = UpcomingItem(LocalDate.parse("2026-12-20"), "A", 1.0, false, "b:1")
        val b = UpcomingItem(LocalDate.parse("2026-12-10"), "B", 1.0, false, "b:2")
        val c = UpcomingItem(LocalDate.parse("2026-12-01"), "C", 1.0, true, "r:3")
        val out = Upcoming.arrange(listOf(c, b, a), listOf("b:1", "r:3"))
        assertEquals(listOf("b:1", "r:3", "b:2"), out.map { it.key })
    }

    /** No saved order means plain date order, exactly as before. */
    @Test fun arrangeWithoutSavedOrderIsDateOrder() {
        val a = UpcomingItem(LocalDate.parse("2026-12-20"), "A", 1.0, false, "b:1")
        val b = UpcomingItem(LocalDate.parse("2026-12-10"), "B", 1.0, false, "b:2")
        assertEquals(listOf("b:2", "b:1"), Upcoming.arrange(listOf(a, b), emptyList()).map { it.key })
    }

    /** Keys survive an amount change and a moved pay date, so a row keeps the place he gave it. */
    @Test fun keysAreStableForBillsAndRecurring() {
        val p = Purchase(id = 1, cardId = 1, amount = 500.0, purchaseDate = "2026-11-10", months = 1)
        val items = Upcoming.list(listOf(card), listOf(p), listOf(rec), today)
        assertEquals("b:1", items.first { !it.recurring }.key)
        assertEquals("r:1", items.first { it.recurring }.key)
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
