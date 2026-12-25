package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReorderLogicTest {

    // Mirrors the app's drop handler: local order list mutates during the grab;
    // on drop the rank is ONE write = rankBetween over the neighbors in the final
    // local order, with the dragged item excluded (desc = newest first).
    private fun reorderLocal(order: MutableList<String>, id: String, dir: Int) {
        val i = order.indexOf(id)
        val j = i + dir
        if (j < 0 || j >= order.size) return
        val t = order[i]; order[i] = order[j]; order[j] = t
    }

    private fun drop(order: List<String>, ranks: MutableMap<String, Double>, id: String, desc: Boolean = true) {
        val others = order.filter { it != id }
        val to = order.indexOf(id)
        val r = rankBetween(others.getOrNull(to - 1)?.let { ranks[it] }, others.getOrNull(to)?.let { ranks[it] }, desc)
        if (r != ranks[id]) ranks[id] = r
    }

    private fun freshRanks(ids: List<String>): MutableMap<String, Double> =
        ids.mapIndexed { i, s -> s to (10000.0 - i * 1000.0) }.toMap().toMutableMap() // desc display: bigger = earlier

    @Test
    fun rankBetweenMiddleAndOpenEnds() {
        assertEquals(1500.0, rankBetween(1000.0, 2000.0, desc = true), 0.0001)
        // desc display: "later" = smaller; before the top element = slightly bigger than it
        assertTrue(rankBetween(null, 8000.0, desc = true) > 8000.0)
        assertTrue(rankBetween(1000.0, null, desc = true) < 1000.0)
        assertEquals(0.0, rankBetween(null, null, desc = true), 0.0)
    }

    @Test
    fun dragThreeStepsDownInOneGrab() {
        val order = mutableListOf("a", "b", "c", "d", "e")
        val ranks = freshRanks(order)
        // hold "a", cross b, c, d - three steps in one grab
        reorderLocal(order, "a", +1); reorderLocal(order, "a", +1); reorderLocal(order, "a", +1)
        drop(order, ranks, "a")
        assertEquals(listOf("b", "c", "d", "a", "e"), order)
        assertEquals(order, order.sortedByDescending { ranks[it]!! })
        assertTrue(ranks["a"]!! < ranks["d"]!! && ranks["a"]!! > ranks["e"]!!)
    }

    @Test
    fun dragTwoStepsUpInOneGrab() {
        val order = mutableListOf("a", "b", "c", "d", "e")
        val ranks = freshRanks(order)
        reorderLocal(order, "d", -1); reorderLocal(order, "d", -1)
        drop(order, ranks, "d")
        assertEquals(listOf("a", "d", "b", "c", "e"), order)
        assertEquals(order, order.sortedByDescending { ranks[it]!! })
    }

    @Test
    fun manySequentialMovesKeepStrictOrder() {
        val order = mutableListOf("a", "b", "c", "d", "e", "f", "g", "h")
        val ranks = freshRanks(order)

        fun move(id: String, steps: Int, dir: Int) {
            repeat(steps) { reorderLocal(order, id, dir) }
            drop(order, ranks, id)
        }

        move("h", 7, -1)   // h to the very top
        move("a", 7, +1)   // a to the very bottom
        move("c", 2, +1)   // c down two
        assertEquals(order, order.sortedByDescending { ranks[it]!! })
        val vals = order.map { ranks[it]!! }
        assertEquals(vals.size, vals.distinct().size)
    }
}

class PaidGroupLogicTest {

    private fun card() = Card(id = 1, name = "Test", cycleStartDay = 1, lastPayDay = 26, creditLimit = 30000.0)

    // A one-month purchase and a two-month installment bought on the same day.
    // Group 1 holds both first installments; group 2 holds the second installment.
    private fun purchases(paidA: Int, paidB: Int) = listOf(
        Purchase(id = 1, cardId = 1, amount = 100.0, purchaseDate = "2026-11-10", months = 1, paidInstallments = paidA),
        Purchase(id = 2, cardId = 1, amount = 200.0, purchaseDate = "2026-11-10", months = 2, paidInstallments = paidB)
    )

    @Test
    fun groupMovesDownOnlyWhenAllItsEntriesArePaid() {
        val c = card()
        val before = Calculator.groupPurchases(c, purchases(0, 0))
        assertEquals(2, before.size)
        assertEquals(false, before[0].allPaid)

        // Pay the first month: group 1 is fully settled (1-month purchase done, installment k=0 paid),
        // group 2 still holds the unpaid second installment.
        val after = Calculator.groupPurchases(c, purchases(1, 1))
        // The settled statement sinks below the unpaid one.
        assertEquals(false, after[0].allPaid)
        assertEquals(true, after[1].allPaid)

        // Mark unpaid brings the group back.
        val undone = Calculator.groupPurchases(c, purchases(0, 1))
        assertEquals(false, undone[0].allPaid)
    }
}
