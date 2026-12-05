package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** One payment that is coming up: a credit card bill or a recurring payment. */
data class UpcomingItem(val date: LocalDate, val label: String, val amount: Double, val recurring: Boolean)

object Upcoming {
    const val HORIZON_DAYS = 90L

    /** Unpaid credit bills per card and pay date, plus recurring payments, soonest first. Overdue bills come first. */
    fun list(cards: List<Card>, purchases: List<Purchase>, recurring: List<Recurring>, today: LocalDate): List<UpcomingItem> {
        val end = today.plusDays(HORIZON_DAYS)
        val bills = cards.flatMap { c ->
            Calculator.monthly(c, purchases, false).filter { !it.date.isAfter(end) }.map { UpcomingItem(it.date, c.label, it.amount, false) }
        }
        val rec = recurring.mapNotNull { r ->
            val d = nextOccurrence(r, today)
            if (d.isAfter(end)) null else UpcomingItem(d, r.name, r.amount, true)
        }
        return (bills + rec).sortedWith(compareBy({ it.date }, { it.label }))
    }

    /** This week = overdue or due within the next 7 days (today included). */
    fun isThisWeek(i: UpcomingItem, today: LocalDate) = !i.date.isAfter(today.plusDays(6))

    /** This month = after this week, up to the end of the current month. */
    fun isThisMonth(i: UpcomingItem, today: LocalDate) = !isThisWeek(i, today) && !i.date.isAfter(java.time.YearMonth.from(today).atEndOfMonth())

    fun weekTotal(items: List<UpcomingItem>, today: LocalDate) = items.filter { isThisWeek(it, today) }.sumOf { it.amount }
}

private fun dayText(d: LocalDate, today: LocalDate): String = when {
    d.isBefore(today) -> "Overdue ($d)"
    d == today -> "Today"
    d == today.plusDays(1) -> "Tomorrow"
    else -> d.toString()
}

/** Home card under Safe to Spend: this week's total and the next two payments. Tap opens the full page. */
@Composable
fun UpcomingCard(items: List<UpcomingItem>, today: LocalDate, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(26.dp))
            .clickable { onClick() }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("UPCOMING", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("This week  EGP ${money(Upcoming.weekTotal(items, today)).substringBefore('.')}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (items.isEmpty()) Text("Nothing due soon", style = MaterialTheme.typography.bodySmall)
        items.take(2).forEach { i ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${dayText(i.date, today)}  ${i.label}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Text(money(i.amount).substringBefore('.'), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
        Text("Tap to see all", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The full Upcoming page, shown as a full-screen dialog from the Home card. */
@Composable
fun UpcomingPage(items: List<UpcomingItem>, today: LocalDate, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Upcoming", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onClose) { Text("Close") }
                }
                val week = items.filter { Upcoming.isThisWeek(it, today) }
                val month = items.filter { Upcoming.isThisMonth(it, today) }
                val later = items.filter { !Upcoming.isThisWeek(it, today) && !Upcoming.isThisMonth(it, today) }
                Section("This Week", week, today)
                Section("This Month", month, today)
                Section("Later (next ${Upcoming.HORIZON_DAYS} days)", later, today)
                Text("Credit bills are the unpaid amounts per card and pay date. Recurring payments come from the Plan page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Section(title: String, list: List<UpcomingItem>, today: LocalDate) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text((if (open) "\u25BE " else "\u25B8 ") + title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(money(list.sumOf { it.amount }), fontWeight = FontWeight.Bold)
    }
    if (open) {
        if (list.isEmpty()) Text("Nothing", style = MaterialTheme.typography.bodySmall)
        list.forEach { i ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(i.label, fontWeight = FontWeight.SemiBold)
                    Text(dayText(i.date, today) + if (i.recurring) " \u2022 recurring" else " \u2022 credit bill", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(money(i.amount), fontWeight = FontWeight.Bold)
            }
        }
    }
}
