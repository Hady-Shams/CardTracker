package com.example.cardtracker

import org.junit.Assert.*
import org.junit.Test

class RulePlanTest {
    private val ref = "D:3"
    private val feeMsg = "Debit Card **7526 fee of EGP 15.50 charged, your available bal.EGP 800.00"
    private val trOut = "Transfer of EGP 1,200.00 sent from your account **7526 to another account"
    private val trIn = "EGP 500.00 has been credited to your account **7526 transfer received"
    private val cashDep = "Cash deposit EGP 3000.00 to account **7526 successful"
    private val payCard = "Payment of EGP 2500.00 to credit card ****6264 from account **7526 done"
    private val rev = "Transaction EGP 100.00 at Shop was reversed to your card **7526"

    @Test fun noRuleOrOldRulesUseNormalPath() {
        assertNull(RulePlans.planFor(null, feeMsg, ref))
        assertNull(RulePlans.planFor(RuleKind.EXPENSE, feeMsg, ref))
        assertNull(RulePlans.planFor(RuleKind.ATM, feeMsg, ref))
        assertNull(RulePlans.planFor(RuleKind.DEPOSIT, cashDep, ref))
    }
    @Test fun feeIsAnExpense() {
        val p = RulePlans.planFor(RuleKind.FEE, feeMsg, ref) as RulePlan.Fee
        assertEquals(15.5, p.amount, 0.001)
        assertEquals("Bank fee", p.merchant)
    }
    @Test fun cashDepositMovesCashIntoCard() {
        val p = RulePlans.planFor(RuleKind.CASH_DEPOSIT, cashDep, ref) as RulePlan.Move
        assertEquals(3000.0, p.amount, 0.001)
        assertEquals("CASH", p.fromRef); assertEquals(ref, p.toRef)
    }
    @Test fun cardPaymentLeavesDebitWithoutExpense() {
        val p = RulePlans.planFor(RuleKind.CARD_PAYMENT, payCard, ref) as RulePlan.Move
        assertEquals(2500.0, p.amount, 0.001)
        assertEquals(ref, p.fromRef); assertEquals("EXT", p.toRef)
    }
    @Test fun transferDirection() {
        val o = RulePlans.planFor(RuleKind.TRANSFER, trOut, ref) as RulePlan.Move
        assertEquals(1200.0, o.amount, 0.001); assertEquals(ref, o.fromRef); assertEquals("EXT", o.toRef)
        val i = RulePlans.planFor(RuleKind.TRANSFER, trIn, ref) as RulePlan.Move
        assertEquals(500.0, i.amount, 0.001); assertEquals("EXT", i.fromRef); assertEquals(ref, i.toRef)
    }
    @Test fun reversalIsSkipped() {
        assertTrue(RulePlans.planFor(RuleKind.REVERSAL, rev, ref) is RulePlan.Skip)
        assertTrue(RulePlans.planFor(RuleKind.IGNORE, rev, ref) is RulePlan.Skip)
    }
    @Test fun noAmountFallsBack() {
        assertNull(RulePlans.planFor(RuleKind.FEE, "no numbers here", ref))
        assertNull(RulePlans.planFor(RuleKind.CASH_DEPOSIT, "no numbers here", ref))
    }
    @Test fun debitOnlyKinds() {
        assertTrue(RuleKind.CARD_PAYMENT in RulePlans.DEBIT_ONLY)
        assertFalse(RuleKind.FEE in RulePlans.DEBIT_ONLY)
        assertFalse(RuleKind.REVERSAL in RulePlans.DEBIT_ONLY)
    }
}
