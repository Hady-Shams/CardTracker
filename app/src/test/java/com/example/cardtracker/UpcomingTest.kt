package com.example.cardtracker

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class UpcomingTest {
    private val today = LocalDate.of(2026, 12, 5)
    private val card = Card(id = 1, name = "T", cycleStartDay = 1, lastPayDay = 26, creditLimit = 1000.0)
    private val rec = Recurring(id = 1, name = "Net", amount = 300.0, yearly = false, nextDate = "2026-12-07")

    @Test fun recurringAndBillsSortedAndWeekTotal() {
        val p = Purchase(id = 1, cardId = 1, amount = 500.0, purchaseDate = "2026-11-10", months = 1)
        val items = Upcoming.list(listOf(card), listOf(p), listOf(rec), today)
        assertTrue(items.size >= 2)
        assertEquals(items.sortedBy { it.date }, items)
        assertTrue(items.any { it.recurring && it.label == "Net" && it.date == LocalDate.of(2026, 12, 7) })
        assertEquals(300.0 + items.filter { !it.recurring && !it.date.isAfter(today.plusDays(6)) }.sumOf { it.amount }, Upcoming.weekTotal(items, today), 0.001)
    }
    @Test fun farRecurringIsLeftOut() {
        val far = Recurring(id = 2, name = "Insurance", amount = 900.0, yearly = true, nextDate = "2027-09-01")
        assertTrue(Upcoming.list(emptyList(), emptyList(), listOf(far), today).isEmpty())
    }
    @Test fun nothingDue() {
        assertTrue(Upcoming.list(listOf(card), emptyList(), emptyList(), today).isEmpty())
        assertEquals(0.0, Upcoming.weekTotal(emptyList(), today), 0.0)
    }

    @Test fun threeSectionsDoNotOverlap() {
        val mk = { d: String -> UpcomingItem(LocalDate.parse(d), "x", 1.0, true) }
        val items = listOf(mk("2026-12-04"), mk("2026-12-05"), mk("2026-12-11"), mk("2026-12-12"), mk("2026-12-31"), mk("2027-01-01"), mk("2027-02-20"))
        val w = items.filter { Upcoming.isThisWeek(it, today) }
        val m = items.filter { Upcoming.isThisMonth(it, today) }
        val l = items.filter { !Upcoming.isThisWeek(it, today) && !Upcoming.isThisMonth(it, today) }
        assertEquals(3, w.size); assertEquals(2, m.size); assertEquals(2, l.size)
        assertEquals(items.size, w.size + m.size + l.size)
    }
}
