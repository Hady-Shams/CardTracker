package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dedupe rules, with fake data: what must stay, what must collapse, what must not come back. */
class DedupeTest {

    private fun f(amount: Double, date: String, merchant: String, card: String?, type: String, ch: Char) =
        TxFacts(amount, date, merchant, card, type, ch)

    // 1. same amount at the same shop, but on different cards: both stay
    @Test fun twoChargesOnDifferentCardsBothStay() {
        val sms = f(250.0, "2026-12-05", "Carrefour", "C:1", "CREDIT", 'S')
        val notif = f(250.0, "2026-12-05", "Carrefour", "D:2", "DEBIT", 'N')
        assertFalse(Dedupe.sameCharge(sms, notif))
        assertFalse(Dedupe.sameCharge(notif, sms))
    }

    // 2. two identical legitimate charges, same card, same day, same channel: both stay
    @Test fun twoIdenticalChargesOnTheSameChannelBothStay() {
        val a = f(30.0, "2026-12-05", "Coffee", "C:1", "CREDIT", 'S')
        val b = f(30.0, "2026-12-05", "Coffee", "C:1", "CREDIT", 'S')
        assertFalse(Dedupe.sameCharge(a, b))
        assertNotEquals(
            Dedupe.replaySmsKey("QNB", "Purchase EGP 30 at Coffee", "2026-12-05"),
            Dedupe.replaySmsKey("QNB", "Purchase EGP 30 at Coffee 2", "2026-12-05")
        )
    }

    // 3. one charge seen as an SMS and as a notification from the same card: one row
    @Test fun oneChargeOnBothChannelsIsSuppressed() {
        val sms = f(398.0, "2026-12-05", "AMAZON MKTPLACE", "C:1", "CREDIT", 'S')
        val notif = f(398.0, "2026-12-05", "Amazon.eg", "C:1", "CREDIT", 'N')
        assertTrue(Dedupe.sameCharge(sms, notif))
        assertTrue(Dedupe.sameCharge(notif, sms))
    }

    @Test fun aDayEitherSideStillCounts() {
        val sms = f(398.0, "2026-12-05", "Amazon", "C:1", "CREDIT", 'S')
        assertTrue(Dedupe.sameCharge(sms, f(398.0, "2026-12-06", "Amazon", "C:1", "CREDIT", 'N')))
        assertTrue(Dedupe.sameCharge(sms, f(398.0, "2026-12-04", "Amazon", "C:1", "CREDIT", 'N')))
        assertFalse(Dedupe.sameCharge(sms, f(398.0, "2026-12-08", "Amazon", "C:1", "CREDIT", 'N')))
    }

    @Test fun differentAmountOrKindIsNotTheSameCharge() {
        val sms = f(398.0, "2026-12-05", "Amazon", "C:1", "CREDIT", 'S')
        assertFalse(Dedupe.sameCharge(sms, f(399.0, "2026-12-05", "Amazon", "C:1", "CREDIT", 'N')))
        assertFalse(Dedupe.sameCharge(sms, f(398.0, "2026-12-05", "Amazon", "C:1", "DEBIT", 'N')))
    }

    @Test fun twoDifferentShopsOnTheSameDayBothStay() {
        val sms = f(120.0, "2026-12-05", "Carrefour", "C:1", "CREDIT", 'S')
        val notif = f(120.0, "2026-12-05", "Metro Market", "C:1", "CREDIT", 'N')
        assertFalse(Dedupe.sameCharge(sms, notif))
        assertFalse(Dedupe.merchantAgrees(Dedupe.normMerchant("Carrefour"), Dedupe.normMerchant("Metro Market")))
    }

    @Test fun theSameShopWritenTwoWaysAgrees() {
        assertTrue(Dedupe.merchantAgrees(Dedupe.normMerchant("AMAZON MKTPLACE"), Dedupe.normMerchant("Amazon.eg")))
        assertTrue(Dedupe.merchantAgrees(Dedupe.normMerchant("TALABAT"), Dedupe.normMerchant("Talabat Egypt")))
        assertFalse(Dedupe.merchantAgrees(Dedupe.normMerchant("Uber"), Dedupe.normMerchant("Uber Eats")))
    }

    @Test fun unknownCardOrMerchantIsNeverProof() {
        assertFalse(Dedupe.sameCharge(
            f(398.0, "2026-12-05", "Amazon", null, "CREDIT", 'S'),
            f(398.0, "2026-12-05", "Amazon", null, "CREDIT", 'N')
        ))
        assertFalse(Dedupe.sameCharge(
            f(398.0, "2026-12-05", "", "C:1", "CREDIT", 'S'),
            f(398.0, "2026-12-05", "", "C:1", "CREDIT", 'N')
        ))
    }

    // 4. a re-posted notification is refused by its own key
    @Test fun rePostedNotificationHasTheSameKey() {
        val a = Dedupe.replayNotifKey("com.bank.app", "0|bank|1", "Purchase EGP 398 at Amazon", "2026-12-05")
        val b = Dedupe.replayNotifKey("com.bank.app", "0|bank|1", "Purchase EGP 398 at Amazon", "2026-12-05")
        assertEquals(a, b)
        assertTrue(a.startsWith("N:"))
        assertNotEquals(a, Dedupe.replayNotifKey("com.bank.app", "0|bank|1", "Purchase EGP 400 at Amazon", "2026-12-05"))
        assertNotEquals(a, Dedupe.replayNotifKey("com.other.app", "0|bank|1", "Purchase EGP 398 at Amazon", "2026-12-05"))
    }

    @Test fun theTwoChannelsNeverShareAKey() {
        val s = Dedupe.replaySmsKey("QNB", "Purchase EGP 398", "2026-12-05")
        val n = Dedupe.replayNotifKey("QNB", "Purchase EGP 398", "Purchase EGP 398", "2026-12-05")
        assertTrue(s.startsWith("S:"))
        assertNotEquals(s, n)
    }

    // 5. a notification arriving after the SMS row was deleted stays deleted
    @Test fun deletedSignatureMatchesTheOtherChannel() {
        val smsRow = f(398.0, "2026-12-05", "Amazon.eg", "C:1", "CREDIT", 'S')
        val notif = f(398.0, "2026-12-05", "AMAZON MKTPLACE", "C:1", "CREDIT", 'N')
        assertTrue(Dedupe.contentSig(smsRow).startsWith("C|"))
        assertTrue(Dedupe.sigMatches(Dedupe.contentSig(smsRow), notif, Dedupe.datesAround(notif.date).toSet()))
        assertFalse(Dedupe.sigMatches(Dedupe.contentSig(smsRow), notif.copy(cardRef = "C:2"), Dedupe.datesAround(notif.date).toSet()))
    }

    @Test fun deletedSignatureCoversTheDayEitherSide() {
        val deleted = f(398.0, "2026-12-05", "Amazon", "C:1", "CREDIT", 'S')
        val next = f(398.0, "2026-12-06", "Amazon", "C:1", "CREDIT", 'N')
        val sigs = Dedupe.datesAround(next.date).map { Dedupe.contentSig(next.copy(date = it)) }
        assertTrue(sigs.contains(Dedupe.contentSig(deleted)))
    }

    @Test fun aDifferentCardIsNotTheDeletedOne() {
        val deleted = f(398.0, "2026-12-05", "Amazon", "C:1", "CREDIT", 'S')
        val other = f(398.0, "2026-12-05", "Amazon", "C:2", "CREDIT", 'N')
        assertNotEquals(Dedupe.contentSig(deleted), Dedupe.contentSig(other))
    }

    @Test fun channelIsReadFromTheStoredKey() {
        assertEquals('S', Dedupe.channelOf(null))
        assertEquals('S', Dedupe.channelOf("S:123-45"))
        assertEquals('N', Dedupe.channelOf("N:123-45"))
        assertEquals('S', Dedupe.channelOf("123-45"))
    }

    @Test fun sourceKeysAreStableAndNormalised() {
        assertEquals(Sources.sms("QNB "), Sources.sms("qnb"))
        assertEquals("sms:qnb", Sources.sms("QNB"))
        assertEquals("app:com.bank", Sources.app("com.bank"))
        assertTrue(Sources.isApp("app:com.bank"))
        assertTrue(Sources.isSms("sms:qnb"))
        assertEquals("com.bank", Sources.key("app:com.bank"))
    }
}
