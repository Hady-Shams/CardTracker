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
        val s = Invest.summary(acc, listOf(InvestEntry(1, 1, "2026-02-01", 1100.0, "")), tr)
        assertEquals(1500.0, s.invested, 0.001); assertEquals(1600.0, s.value, 0.001); assertEquals(100.0, s.change, 0.001)
        assertEquals(6.67, s.pct!!, 0.01)
    }

    @Test fun otherAccountIgnored() {
        val s = Invest.summary(acc, emptyList(), listOf(t(1, "D:1", "I:2", 999.0, "2026-01-01")))
        assertEquals(0.0, s.invested, 0.001)
    }
}
