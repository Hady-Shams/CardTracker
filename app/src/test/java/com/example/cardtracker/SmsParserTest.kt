package com.example.cardtracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SmsParserTest {
    @Test fun qnb1() {
        val t = SmsParser.parse("Your Credit Card ****6264 had a Successful transaction of EGP 519.99 @Google Orecraft Orc M, your available bal.EGP 15673.67. For Inquiries call 19700.")
        assertNotNull(t)
        assertEquals(519.99, t!!.amount, 0.001)
        assertEquals("Google Orecraft Orc M", t.merchant)
        assertEquals("6264", t.last4)
    }
    @Test fun qnb2() {
        val t = SmsParser.parse("Your Credit Card ****6264 had a Successful transaction of EGP 126.3 @DiDi, your available bal.EGP 14946.36. For Inquiries call 19700.")
        assertEquals(126.3, t!!.amount, 0.001)
        assertEquals("DiDi", t.merchant)
    }
    @Test fun valu() {
        val t = SmsParser.parse("تم قبول خطتك مع ڤاليو لدفع 398.0 من amazon Retail Ecommerce")
        assertEquals(398.0, t!!.amount, 0.001)
        assertEquals("valU: amazon Retail Ecommerce", t.merchant)
        assertNull(t.last4)
    }
    @Test fun qnbStatementParsed() {
        val body = "عزيزي العميل، بيان بطاقة الائتمان المنتهية بـ6264 لشهر نوفمبر 2026 بمبلغ 6053.16 جنيه، " +
            "الحد الأدنى للسداد 302.66 جنيه، يرجى السداد قبل 27/12/2026، رصيد النقاط الحالي 7498."
        val st = SmsParser.parseStatement(body)
        assertNotNull(st)
        assertEquals(6053.16, st!!.amount!!, 0.001)
        assertEquals(302.66, st.minimum!!, 0.001)
        assertEquals("2026-12-27", st.due)
        assertEquals("2026-11", st.month)
        assertEquals(7498, st.points)
        // A statement is never a purchase.
        assertNull(SmsParser.parse(body))
    }

    @Test fun statementWithNegativeAmounts() {
        val body = "بيان بطاقتك المنتهية 6264 لشهر ديسمبر بمبلغ -1200.50 جنيه، الحد الادنى للسداد -60.00 جنيه، " +
            "تاريخ الاستحقاق 26/01/2027، رصيد نقاطك 12500"
        val st = SmsParser.parseStatement(body)
        assertNotNull(st)
        assertEquals(1200.50, st!!.amount!!, 0.001)
        assertEquals(60.00, st.minimum!!, 0.001)
        assertEquals("2027-01-26", st.due)
        // December statement due in January: the statement year is the one before the due year.
        assertEquals("2026-12", st.month)
        assertEquals(12500, st.points)
    }

    @Test fun realQnbStatementVerbatim() {
        val body = "كشف حساب بطاقتك الائتمانية 6264**** لشهر نوفمبر هو -6053.16 جم، الحد الأدنى للسداد هو -302.66 جم " +
            "ويستحق قبل 27/12/2026 ، رصيد النقاط الحالي 7498 يمكنك السداد و استبدال رصيد نقاطك عن طريق الخدمة " +
            "المصرفية عبر المحمول https://onelink.to/pfchdj"
        assertEquals("6264", SmsParser.statementLast4Of(body))
        val st = SmsParser.parseStatement(body)
        assertNotNull(st)
        assertEquals(6053.16, st!!.amount!!, 0.001)
        assertEquals(302.66, st.minimum!!, 0.001)
        assertEquals("2026-12-27", st.due)
        assertEquals("2026-11", st.month)
        assertEquals(7498, st.points)
        assertNull(SmsParser.parse(body))
    }

    @Test fun statementWithoutCurrencyWord() {
        val body = "بيان بطاقة رقم 6264 لشهر اكتوبر: المبلغ 3,450.75 والحد الادنى 172.54 والسداد قبل 26/11/2026 ورصيد النقاط 210"
        val st = SmsParser.parseStatement(body)
        assertNotNull(st)
        assertEquals(3450.75, st!!.amount!!, 0.001)
        assertEquals(172.54, st.minimum!!, 0.001)
        assertEquals("2026-11-26", st.due)
        assertEquals("2026-10", st.month)
        assertEquals(210, st.points)
    }

    @Test fun purchaseIsNotAStatement() {
        assertNull(SmsParser.parseStatement("Your Credit Card ****6264 had a Successful transaction of EGP 519.99 @Google Orecraft Orc M, your available bal.EGP 15673.67. For Inquiries call 19700."))
    }

    @Test fun otpIgnored() {
        assertNull(SmsParser.parse("Your OTP is 123456 for transaction of EGP 100"))
    }

    @Test fun realDebitMessage() {
        val body = "Your Debit Card **7526 had a Successful transaction of EGP 2000.00 @BNA Cham. 5th Floor  H.O,your available bal.EGP294.49 for lost/stolen card call 19700"
        val r = SmsParser.parse(body)
        org.junit.Assert.assertNotNull(r)
        org.junit.Assert.assertEquals(2000.0, r!!.amount, 0.001)
        org.junit.Assert.assertTrue(r.debit)
        org.junit.Assert.assertEquals("7526", SmsParser.last4Of(body))
        org.junit.Assert.assertEquals(294.49, SmsParser.balanceOf(body)!!, 0.001)
        org.junit.Assert.assertEquals("BNA Cham", r.merchant)
    }

    @Test fun debitMessagesAreParsedAsDebit() {
        val r=SmsParser.parse("Debit Card ****1234 had a Successful transaction of EGP 100.00 @Shop, 01/01")
        org.junit.Assert.assertNotNull(r)
        org.junit.Assert.assertTrue(r!!.debit)
        org.junit.Assert.assertNotNull(SmsParser.parse("Credit Card ****6264 had a Successful transaction of EGP 519.99 @Shop, 01/01"))
    }

    @Test fun installmentsStayVisibleInEveryMonth() {
        val card = Card(id = 1, name = "T", cycleStartDay = 1, lastPayDay = 26, creditLimit = 1000.0)
        val p = Purchase(id = 1, cardId = 1, amount = 300.0, purchaseDate = "2026-01-10", months = 3, paidInstallments = 2, installmentAmount = 100.0)
        val g = Calculator.groupPurchases(card, listOf(p))
        org.junit.Assert.assertEquals(3, g.size)
        // Unpaid statements come first now, then the settled ones in pay-date order.
        org.junit.Assert.assertEquals(listOf(false, true, true), g.map { it.entries[0].paid })
        org.junit.Assert.assertEquals(100.0, g[0].entries[0].amount, 0.001)
    }

    @Test fun owedOverrideRecalculatesAvailable() {
        val card = Card(id = 1, name = "T", cycleStartDay = 1, lastPayDay = 26, creditLimit = 1000.0, owedOverride = 400.0)
        val p = Purchase(id = 1, cardId = 1, amount = 300.0, purchaseDate = "2026-01-10", months = 1, paidInstallments = 0, installmentAmount = 300.0)
        val s = Calculator.summarize(card, listOf(p), java.time.LocalDate.of(2026, 1, 15))
        org.junit.Assert.assertEquals(400.0, s.remaining, 0.01)
        org.junit.Assert.assertEquals(600.0, s.available, 0.01)
        org.junit.Assert.assertTrue(s.owedOverridden)
        org.junit.Assert.assertEquals(300.0, s.owedDefault, 0.01)
    }

    @Test fun recurringNextDate() {
        val r = Recurring(name = "Netflix", amount = 199.0, yearly = false, nextDate = "2026-10-31")
        org.junit.Assert.assertEquals(java.time.LocalDate.of(2026, 11, 30), nextOccurrence(r, java.time.LocalDate.of(2026, 11, 27)))
        org.junit.Assert.assertEquals(java.time.LocalDate.of(2026, 12, 31), nextOccurrence(r, java.time.LocalDate.of(2026, 12, 1)))
        val y = Recurring(name = "iCloud", amount = 200.0, yearly = true, nextDate = "2026-01-20")
        org.junit.Assert.assertEquals(java.time.LocalDate.of(2027, 1, 20), nextOccurrence(y, java.time.LocalDate.of(2026, 11, 27)))
    }

    @Test fun categorySpendCombinesCreditAndExpenses() {
        val p = Purchase(id = 1, cardId = 1, amount = 300.0, purchaseDate = "2026-11-10", months = 1, paidInstallments = 0, category = "Food", refunded = 50.0)
        val e = Expense(amount = 100.0, date = "2026-11-12", category = "Food")
        val m = monthCategorySpend(listOf(p), listOf(e), java.time.YearMonth.of(2026, 11))
        org.junit.Assert.assertEquals(350.0, m["Food"]!!, 0.01)
    }
}
