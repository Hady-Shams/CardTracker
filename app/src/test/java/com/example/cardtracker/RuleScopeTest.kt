package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A taught rule can belong to one app or one SMS sender, and scoped rules are checked first. */
class RuleScopeTest {

    private val any = SmsRule("purchase", RuleKind.EXPENSE, null)
    private val bankApp = SmsRule("purchase", RuleKind.IGNORE, "app:com.bank")
    private val qnb = SmsRule("purchase", RuleKind.ATM, "sms:qnb")

    @Test fun aScopedRuleWinsOverTheGlobalOne() {
        assertEquals(RuleKind.IGNORE, matchRule(listOf(any, bankApp), "Purchase EGP 10", "app:com.bank"))
        assertEquals(RuleKind.ATM, matchRule(listOf(any, qnb), "Purchase EGP 10", "sms:qnb"))
    }

    @Test fun aScopedRuleDoesNotLeakToAnotherSource() {
        assertEquals(RuleKind.EXPENSE, matchRule(listOf(any, bankApp), "Purchase EGP 10", "app:com.other"))
        assertEquals(RuleKind.EXPENSE, matchRule(listOf(any, bankApp), "Purchase EGP 10", "sms:qnb"))
    }

    @Test fun aRuleForOneSenderDoesNotCoverSmsInGeneral() {
        assertNull(matchRule(listOf(qnb), "Purchase at ATM", null))
        assertNull(matchRule(listOf(qnb), "Purchase at ATM", "sms:cib"))
    }

    @Test fun theGlobalRuleStillAppliesWhenNothingIsScoped() {
        assertEquals(RuleKind.EXPENSE, matchRule(listOf(any), "Purchase EGP 10", "app:com.bank"))
        assertEquals(RuleKind.EXPENSE, matchRule(listOf(any), "Purchase EGP 10", null))
    }

    @Test fun thePhraseHasToAppearInTheMessage() {
        assertNull(matchRule(listOf(any), "Cash withdrawal EGP 10", null))
        assertNull(matchRule(listOf(SmsRule("   ", RuleKind.IGNORE, null)), "anything", null))
    }

    @Test fun theFirstSavedScopedRuleWins() {
        val other = SmsRule("purchase", RuleKind.DEPOSIT, "app:com.bank")
        assertEquals(RuleKind.DEPOSIT, matchRule(listOf(other, bankApp), "Purchase EGP 10", "app:com.bank"))
        assertEquals(RuleKind.IGNORE, matchRule(listOf(bankApp, other), "Purchase EGP 10", "app:com.bank"))
    }

    @Test fun matchingIgnoresCaseAndSpacing() {
        val spaced = SmsRule("Cash   Withdrawal", RuleKind.ATM, null)
        assertEquals(RuleKind.ATM, matchRule(listOf(spaced), "cash withdrawal at machine", null))
    }
}
