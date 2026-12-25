package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

data class SafeResult(
    val income: Double, val debitCash: Double, val recurring: Double,
    val creditDue: Double, val creditDueByCard: List<Pair<String, Double>>,
    val dueLater: Double, val dueLaterByCard: List<Pair<String, Double>>
) {
    val safe get() = income - debitCash - recurring - creditDue
}

object SafeToSpend {
    /** Whole month, cash basis: credit counts when its bill is due, not when you buy. */
    fun compute(
        cards: List<Card>, purchases: List<Purchase>, expenses: List<Expense>,
        recurring: List<Recurring>, income: List<Income>, today: LocalDate
    ): SafeResult {
        val ym = YearMonth.from(today)
        val end = ym.atEndOfMonth()
        val inc = income.filter { ymOf(it.date) == ym }.sumOf { it.amount }
        val dc = expenses.filter { ymOf(it.date) == ym }.sumOf { it.amount }
        val rec = recurring.filter { !nextOccurrence(it, today).isAfter(end) }.sumOf { it.amount }
        val dueNow = mutableListOf<Pair<String, Double>>()
        val later = mutableListOf<Pair<String, Double>>()
        cards.forEach { c ->
            val rows = Calculator.monthly(c, purchases, true)
            val start = ym.atDay(1)
            val a = rows.filter { !it.date.isAfter(end) && (!it.date.isBefore(start) || !it.paid) }.sumOf { it.amount }
            val b = rows.filter { it.date.isAfter(end) }.sumOf { it.amount }
            if (a > 0) dueNow.add(c.label to a)
            if (b > 0) later.add(c.label to b)
        }
        return SafeResult(inc, dc, rec, dueNow.sumOf { it.second }, dueNow, later.sumOf { it.second }, later)
    }
}

data class SpentLine(val date: LocalDate, val title: String, val sub: String, val amount: Double, val paid: Boolean = false)

object SpentBreakdown {
    /** Same filters as SafeToSpend.compute, but item by item, so the lines add up to the Spent number. */
    fun lines(cards: List<Card>, purchases: List<Purchase>, expenses: List<Expense>, today: LocalDate): Pair<List<SpentLine>, List<SpentLine>> {
        val ym = YearMonth.from(today)
        val end = ym.atEndOfMonth()
        val start = ym.atDay(1)
        val dc = expenses.filter { ymOf(it.date) == ym }.sortedBy { it.date }.map {
            SpentLine(LocalDate.parse(it.date), it.merchant.ifBlank { "No merchant" },
                if (it.type == "DEBIT") "Debit" else "Cash", it.amount)
        }
        val cr = mutableListOf<SpentLine>()
        cards.forEach { c ->
            purchases.filter { it.cardId == c.id }.forEach { p ->
                val unp = Calculator.unpaidAmounts(p)
                val m = p.months.coerceAtLeast(1)
                val paidN = p.paidInstallments.coerceIn(0, m)
                fun add(k: Int, a: Double, paid: Boolean) {
                    val d = Calculator.installmentPayDate(c, p, k)
                    if (a > 0.000001 && !d.isAfter(end) && (!d.isBefore(start) || !paid)) {
                        val inst = if (m > 1) " \u2022 installment ${k + 1}/$m" else ""
                        cr.add(SpentLine(d, p.description.ifBlank { "Purchase" }, "${c.label}$inst \u2022 " + if (paid) "paid" else "unpaid", a, paid))
                    }
                }
                for (k in 0 until paidN) add(k, Calculator.installmentOf(p), true)
                unp.forEachIndexed { j, a -> add(paidN + j, a, false) }
            }
        }
        return dc to cr.sortedBy { it.date }
    }
}

private fun w(v: Double) = amtShort(v)

@Composable
fun TotalSpentCard(total: Double, budget: Double, safe: Double, showSafe: Boolean = true, onClick: () -> Unit) {
    val on = MaterialTheme.colorScheme.onPrimary
    val ratio = if (budget > 0) (total / budget).toFloat() else 0f
    // The card keeps its purple; the safe-to-spend number is the only thing that carries the state.
    val safeCol = if (safe > 0) Color(0xFF4CC9A0) else Color(0xFFB3261E)
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(28.dp))
            .clickable { onClick() }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("TOTAL SPENT", color = on.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Text(
            "EGP " + amt(total) + if (budget > 0) " / " + amtShort(budget) else "",
            color = on, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1
        )
        // Measured spent against the limit, so the bar agrees with the slash above it.
        // Hidden in privacy mode: a filled bar gives away the share the dots hide.
        if (budget > 0 && !UiState.hideAmounts) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(on.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(ratio.coerceIn(0f, 1f)).fillMaxHeight().background(on))
            }
        }
        // Optional: gone when he turns it off, or when the month has no income to measure against.
        if (showSafe) {
            Column(
                Modifier.fillMaxWidth().background(on.copy(alpha = 0.14f), RoundedCornerShape(16.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Safe to spend", color = on, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(10.dp))
                    Text(amt(safe), color = safeCol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text("Tap to see details", color = on.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
