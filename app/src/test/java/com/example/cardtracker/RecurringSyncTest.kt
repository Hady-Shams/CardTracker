package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecurringSyncTest {

    private fun bill(id: Int, name: String, amount: Double, next: String, yearly: Boolean = false) =
        Recurring(id = id, name = name, amount = amount, yearly = yearly, nextDate = next)

    /** Two bills with the same name: both are offered, and picking one moves only that one. */
    @Test
    fun twoSameNameBillsOnlyThePickedOneMoves() {
        val a = bill(1, "Electricity", 600.0, "2026-12-20")
        val b = bill(2, "Electricity", 580.0, "2026-12-25")
        val cands = RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-12"), listOf(a, b))
        assertEquals(2, cands.size)
        val picked = cands.first { it.recurring.id == 1 }
        assertEquals(LocalDate.parse("2026-12-20"), picked.occurrence)
        assertEquals(LocalDate.parse("2027-01-20"), picked.newDate)
        val other = cands.first { it.recurring.id == 2 }
        assertEquals(LocalDate.parse("2026-12-25"), other.occurrence)
        assertEquals(LocalDate.parse("2027-01-25"), other.newDate)
    }

    /** After the bill moved, the same expense cannot offer it again. */
    @Test
    fun theMovedBillIsNotOfferedToTheSameExpenseAgain() {
        val moved = bill(1, "Electricity", 640.0, "2027-01-20")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-12"), listOf(moved)).isEmpty())
    }

    /** A second expense in the same period does not advance the same bill a second time. */
    @Test
    fun secondExpenseInTheSamePeriodDoesNotAdvanceAgain() {
        val moved = bill(1, "Electricity", 640.0, "2027-01-20")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-14"), listOf(moved)).isEmpty())
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-20"), listOf(moved)).isEmpty())
    }

    @Test
    fun farAwayOccurrenceIsNotOffered() {
        val b = bill(1, "Electricity", 600.0, "2027-01-20")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-11-01"), listOf(b)).isEmpty())
    }

    /** The same calendar month always matches, however far apart the two days are inside it. */
    @Test
    fun theSameMonthMatchesEvenAtOppositeEnds() {
        val b = bill(1, "Electricity", 600.0, "2027-01-28")
        assertEquals(1, RecurringSync.candidates("Electricity", LocalDate.parse("2027-01-02"), listOf(b)).size)
        assertEquals(1, RecurringSync.candidates("Electricity", LocalDate.parse("2027-01-31"), listOf(b)).size)
    }

    /** No allowance across the boundary: a bill due on the 1st is not offered to an expense in the previous month. */
    @Test
    fun aBillDueNextMonthIsNeverOfferedEarly() {
        val b = bill(1, "Electricity", 600.0, "2027-01-01")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-31"), listOf(b)).isEmpty())
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-28"), listOf(b)).isEmpty())
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-20"), listOf(b)).isEmpty())
        // and the other way round: a bill due on the 31st is not offered to an expense on the 1st of the next month
        val c = bill(2, "Electricity", 600.0, "2026-12-31")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2027-01-01"), listOf(c)).isEmpty())
    }

    @Test
    fun aMonthEndBillClampsToTheShorterMonth() {
        val b = bill(1, "Gas", 200.0, "2027-01-31")
        val c = RecurringSync.candidates("Gas", LocalDate.parse("2027-01-30"), listOf(b)).single()
        assertEquals(LocalDate.parse("2027-02-28"), c.newDate)
    }

    @Test
    fun aYearlyBillMovesOneYear() {
        val b = bill(1, "Insurance", 3000.0, "2027-03-15", yearly = true)
        val c = RecurringSync.candidates("Insurance", LocalDate.parse("2027-03-10"), listOf(b)).single()
        assertEquals(LocalDate.parse("2028-03-15"), c.newDate)
    }

    @Test
    fun aBillWithAnUnreadableDateIsNeverOffered() {
        val b = bill(1, "Electricity", 600.0, "not a date")
        assertTrue(RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-12"), listOf(b)).isEmpty())
    }

    @Test
    fun namesMatchLooselyButNotRandomly() {
        assertTrue(RecurringSync.matches("Electricity bill", "Electricity"))
        assertTrue(RecurringSync.matches("ELECTRICITY", "electricity"))
        assertFalse(RecurringSync.matches("Rent", "Electricity"))
        assertFalse(RecurringSync.matches("", "Electricity"))
        assertFalse(RecurringSync.matches("Electricity", "  "))
    }

    /** The amount is never used to break a tie, so a matching amount does not narrow the list. */
    @Test
    fun amountNeverNarrowsTheCandidates() {
        val near = bill(1, "Electricity", 600.0, "2026-12-20")
        val far = bill(2, "Electricity", 640.0, "2026-12-25")
        assertEquals(2, RecurringSync.candidates("Electricity", LocalDate.parse("2026-12-12"), listOf(near, far)).size)
    }
}
