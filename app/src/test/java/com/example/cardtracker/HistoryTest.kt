package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryTest {
    @Test
    fun countLabelAll() {
        assertEquals("128 expenses", historyCountLabel(128, "ALL", false))
        assertEquals("1 expense", historyCountLabel(1, "ALL", false))
        assertEquals("4 marked expenses", historyCountLabel(4, "ALL", true))
    }

    @Test
    fun countLabelTyped() {
        assertEquals("12 debit expenses", historyCountLabel(12, "DEBIT", false))
        assertEquals("3 marked debits", historyCountLabel(3, "DEBIT", true))
        assertEquals("1 marked debit", historyCountLabel(1, "DEBIT", true))
        assertEquals("2 cash expenses", historyCountLabel(2, "CASH", false))
    }

    @Test
    fun filterLabels() {
        assertEquals("All", historyFilterLabel("ALL"))
        assertEquals("Credit", historyFilterLabel("CREDIT"))
        assertEquals("Debit", historyFilterLabel("DEBIT"))
        assertEquals("Cash", historyFilterLabel("CASH"))
    }

    @Test
    fun dateLabels() {
        assertEquals("Dec 2026", historyMonthLabel("2026-12"))
        assertEquals("Jan 2027", historyMonthLabel("2027-01"))
        assertEquals("21 Dec", historyDayLabel("2026-12-21"))
        assertEquals("1 Jan", historyDayLabel("2027-01-01"))
        assertEquals("bad", historyMonthLabel("bad"))
        assertEquals("bad", historyDayLabel("bad"))
    }
}
