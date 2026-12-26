package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFeaturesTest {

    // ---- recurring detection ----
    private fun items(name: String, amount: Double, months: List<String>) =
        months.map { Triple(name, amount, "$it-05") }

    @Test
    fun recurring_detectsThreeMonthsSimilarAmount() {
        val found = Analytics.detectRecurring(items("Netflix", 240.0, listOf("2026-09", "2026-10", "2026-11")))
        assertEquals(1, found.size)
        assertEquals("Netflix", found[0].name)
        assertEquals(3, found[0].months)
    }

    @Test
    fun recurring_needsThreeDifferentMonths() {
        val found = Analytics.detectRecurring(items("Gym", 500.0, listOf("2026-10", "2026-10", "2026-11")))
        assertTrue(found.isEmpty())
    }

    @Test
    fun recurring_rejectsVaryingAmounts() {
        val rows = listOf(
            Triple("Shop", 100.0, "2026-09-01"),
            Triple("Shop", 900.0, "2026-10-01"),
            Triple("Shop", 300.0, "2026-11-01")
        )
        assertTrue(Analytics.detectRecurring(rows).isEmpty())
    }

    @Test
    fun recurring_respectsExclusions() {
        val found = Analytics.detectRecurring(items("Netflix", 240.0, listOf("2026-09", "2026-10", "2026-11")), setOf("netflix"))
        assertTrue(found.isEmpty())
    }

    // ---- currency conversion ----
    @Test
    fun currency_convertsAndNotes() {
        val (egp, note) = Analytics.toEgp(50.0, "USD", 48.0)
        assertEquals(2400.0, egp, 0.001)
        assertEquals("(50 USD @ 48)", note)
    }

    @Test
    fun currency_egpUnchanged() {
        val (egp, note) = Analytics.toEgp(120.0, "EGP", 1.0)
        assertEquals(120.0, egp, 0.001)
        assertNull(note)
    }

    // ---- unusual expense ----
    @Test
    fun unusual_flagsBigOutlier() {
        val month = listOf(100.0, 120.0, 90.0, 110.0, 5000.0)
        assertTrue(Analytics.isUnusual(5000.0, month))
        assertFalse(Analytics.isUnusual(120.0, month))
        assertEquals(1, Analytics.unusualCount(month))
    }

    @Test
    fun unusual_floorProtectsSmallAmounts() {
        assertFalse(Analytics.isUnusual(900.0, listOf(10.0, 20.0)))
    }

    // ---- CSV ----
    @Test
    fun csv_headerRowsAndEscaping() {
        val csv = Analytics.buildCsv(
            purchases = listOf(Purchase(cardId = 1, amount = 250.0, purchaseDate = "2026-11-02", description = "Store, Main St", category = "Shopping")),
            expenses = listOf(Expense(amount = 80.0, date = "2026-11-01", merchant = "Cafe", category = "Food", type = "CASH")),
            cardNames = mapOf(1 to "Visa-1234"), debitNames = emptyMap()
        )
        val lines = csv.trim().lines()
        assertEquals("date,type,merchant,category,amount,card", lines[0])
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("2026-11-01,CASH,Cafe,Food,80.00,Cash"))
        assertTrue(lines[2].contains("\"Store, Main St\""))
        assertTrue(lines[2].endsWith("Visa-1234"))
    }

    // ---- receipt parsing ----
    @Test
    fun receipt_prefersTotalLine() {
        val (amount, merchant) = Analytics.parseReceipt("Carrefour Market\nMilk 45.00\nBread 20.00\nTOTAL 65.00\nThank you")
        assertEquals(65.0, amount!!, 0.001)
        assertEquals("Carrefour Market", merchant)
    }

    @Test
    fun receipt_emptyText() {
        val (amount, merchant) = Analytics.parseReceipt("")
        assertNull(amount)
        assertNull(merchant)
    }

    // ---- credit left after Mark paid ----
    @Test
    fun creditAfterPaymentDoesNotDoubleCountOldCredit() {
        // His case: statement 6164.58, credit 13.02, so the dialog prefilled 6151.56; he paid 6165.
        val netDue = 6164.58 - 13.02
        assertEquals(0.42, Calculator.creditAfterPayment(6165.0, netDue, 13.02), 0.001)
        // Paying exactly the prefill keeps no credit.
        assertEquals(0.0, Calculator.creditAfterPayment(netDue, netDue, 13.02), 0.001)
        // Part payment leaves no credit, never a negative one.
        assertEquals(0.0, Calculator.creditAfterPayment(1000.0, netDue, 13.02), 0.001)
        // No old credit: the whole overpayment stays.
        assertEquals(13.44, Calculator.creditAfterPayment(6165.0, 6151.56, 0.0), 0.001)
    }

    // ---- statement date: "Move to next" ----
    @Test
    fun statementMoveGoesExactlyOneMonthLater() {
        val c = Card(id = 1, name = "QNB", cycleStartDay = 1, lastPayDay = 26, creditLimit = 30000.0)
        val buy = java.time.LocalDate.of(2026, 11, 10)
        assertEquals(java.time.LocalDate.of(2026, 12, 26), Calculator.firstPayDate(c, buy))
        val moved = Calculator.nextStatementDate(c, buy)
        assertEquals(java.time.LocalDate.of(2027, 1, 26), Calculator.firstPayDate(c, moved))
        val again = Calculator.nextStatementDate(c, moved)
        assertEquals(java.time.LocalDate.of(2027, 2, 26), Calculator.firstPayDate(c, again))
    }

    @Test
    fun statementMoveCarriesEveryInstallment() {
        val c = Card(id = 1, name = "QNB", cycleStartDay = 16, lastPayDay = 1, creditLimit = 30000.0)
        val p = Purchase(id = 1, cardId = 1, amount = 900.0, purchaseDate = "2026-11-20", months = 3)
        val before = (0..2).map { Calculator.installmentPayDate(c, p, it) }
        val moved = p.copy(settlementDate = Calculator.nextStatementDate(c, Calculator.effectiveDate(p)).toString())
        val after = (0..2).map { Calculator.installmentPayDate(c, moved, it) }
        before.zip(after).forEach { (b, a) -> assertEquals(b.plusMonths(1), a) }
    }
}
