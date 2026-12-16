package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Test

class InvestTest {
    private val acc = InvestAccount(id = 1, name = "Broker", startBalance = 0.0, color = 0, sortOrder = 0, archived = false)
    private fun t(id: Int, from: String, to: String, amt: Double, date: String) = Transfer(id = id, fromRef = from, toRef = to, amount = amt, date = date)

    @Test fun noValueTypedUsesInvested() {
        val s = Invest.summary(acc, emptyList(), listOf(t(1, "D:1", "I:1", 1000.0, "2026-01-01"), t(2, "I:1", "CASH", 200.0, "2026-01-05")))
        assertEquals(800.0, s.invested, 0.001); assertEquals(800.0, s.value, 0.001); assertEquals(0.0, s.change, 0.001)
    }

    @Test fun typedValueAndLaterTransfers() {
        val tr = listOf(t(1, "D:1", "I:1", 1000.0, "2026-01-01"), t(2, "D:1", "I:1", 500.0, "2026-02-10"))
        // The typed value remembers 1,000 had already been moved in when it was saved.
        val s = Invest.summary(acc, listOf(InvestEntry(1, 1, "2026-02-01", 1100.0, "", 1000.0)), tr)
        assertEquals(1500.0, s.invested, 0.001); assertEquals(1600.0, s.value, 0.001); assertEquals(100.0, s.change, 0.001)
        assertEquals(6.67, s.pct!!, 0.01)
    }

    /** Typing a value and then moving money in on the same day used to show a false loss. */
    @Test fun sameDayTransferAfterTypingIsNewMoneyNotALoss() {
        val tr = listOf(t(1, "D:1", "I:1", 1000.0, "2026-02-01"), t(2, "D:1", "I:1", 200.0, "2026-02-01"))
        val s = Invest.summary(acc, listOf(InvestEntry(1, 1, "2026-02-01", 1000.0, "", 1000.0)), tr)
        assertEquals(1200.0, s.invested, 0.001); assertEquals(1200.0, s.value, 0.001); assertEquals(0.0, s.change, 0.001)
    }

    /** The other order on the same day: money in first, then the value already includes it. */
    @Test fun sameDayTransferBeforeTypingIsAlreadyIncluded() {
        val tr = listOf(t(1, "D:1", "I:1", 1000.0, "2026-02-01"), t(2, "D:1", "I:1", 200.0, "2026-02-01"))
        val s = Invest.summary(acc, listOf(InvestEntry(1, 1, "2026-02-01", 1200.0, "", 1200.0)), tr)
        assertEquals(1200.0, s.invested, 0.001); assertEquals(1200.0, s.value, 0.001); assertEquals(0.0, s.change, 0.001)
    }

    /** A backdated transfer added later is new money, so it counts on top of the typed value. */
    @Test fun backdatedTransferAddedLaterCounts() {
        val tr = listOf(t(1, "D:1", "I:1", 1000.0, "2026-02-01"), t(2, "D:1", "I:1", 500.0, "2026-01-15"))
        val s = Invest.summary(acc, listOf(InvestEntry(1, 1, "2026-02-01", 1000.0, "", 1000.0)), tr)
        assertEquals(1500.0, s.invested, 0.001); assertEquals(1500.0, s.value, 0.001); assertEquals(0.0, s.change, 0.001)
    }

    /** The snapshot a typed value stores: net transfers on or before its date, nothing after. */
    @Test fun snapshotStopsAtTheEntryDate() {
        val tr = listOf(t(1, "D:1", "I:1", 1000.0, "2026-02-01"), t(2, "D:1", "I:1", 200.0, "2026-02-05"), t(3, "I:1", "CASH", 50.0, "2026-01-20"))
        assertEquals(950.0, Invest.netThrough(1, tr, "2026-02-01"), 0.001)
        assertEquals(1150.0, Invest.netThrough(1, tr, "2026-02-05"), 0.001)
    }

    @Test fun otherAccountIgnored() {
        val s = Invest.summary(acc, emptyList(), listOf(t(1, "D:1", "I:2", 999.0, "2026-01-01")))
        assertEquals(0.0, s.invested, 0.001)
    }
}
