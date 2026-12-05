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

private fun w(v: Double) = money(v).substringBefore('.')

@Composable
fun SafeToSpendCard(r: SafeResult, month: String, onClick: () -> Unit) {
    val neg = r.safe < 0
    val c1 = if (neg) Color(0xFFE5484D) else Color(0xFF4CC9A0)
    val c2 = if (neg) Color(0xFF7A1F22) else Color(0xFF1F7A5E)
    val ink = Color.White
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(c1, c2)), RoundedCornerShape(28.dp))
            .clickable { onClick() }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("SAFE TO SPEND THIS MONTH", color = ink.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        if (r.income <= 0) {
            Text("Add this month's income", color = ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Tap here to add it", color = ink.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
        } else {
            Text("EGP ${money(r.safe).substringBefore('.')}", color = ink, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text("Debit + Cash this month: ${w(r.debitCash)}", color = ink.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
            Text("Credit bills due this month: ${w(r.creditDue)}", color = ink.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
            Text("Income ${w(r.income)}   Recurring still due ${w(r.recurring)}", color = ink.copy(alpha = 0.92f), style = MaterialTheme.typography.bodySmall)
        }
        Text("Credit due later: ${w(r.dueLater)}", color = ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        Text("Tap for income and details", color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}
