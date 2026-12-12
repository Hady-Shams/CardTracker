package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One payment that is coming up: a credit card bill or a recurring payment. */
data class UpcomingItem(val date: LocalDate, val label: String, val amount: Double, val recurring: Boolean)

object Upcoming {
    /**
     * Unpaid credit bills per card and pay date, plus recurring payments, soonest first.
     * No horizon: everything from today on is returned, however far away, and the page groups it.
     */
    fun list(cards: List<Card>, purchases: List<Purchase>, recurring: List<Recurring>, today: LocalDate): List<UpcomingItem> {
        val bills = cards.flatMap { c ->
            Calculator.monthly(c, purchases, false).map { UpcomingItem(it.date, c.label, it.amount, false) }
        }
        val rec = recurring.map { r -> UpcomingItem(nextOccurrence(r, today), r.name, r.amount, true) }
        return (bills + rec).sortedWith(compareBy({ it.date }, { it.label }))
    }

    /** This month = everything up to the end of the current month, today and any overdue item included. */
    fun isThisMonth(i: UpcomingItem, today: LocalDate) = !i.date.isAfter(YearMonth.from(today).atEndOfMonth())

    /** Everything after this month, which the page splits by month. */
    fun isLater(i: UpcomingItem, today: LocalDate) = !isThisMonth(i, today)
}

private fun dayText(d: LocalDate, today: LocalDate): String = when {
    d.isBefore(today) -> "Overdue ($d)"
    d == today -> "Today"
    d == today.plusDays(1) -> "Tomorrow"
    else -> d.toString()
}

private val MONTH_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** Home card under Safe to Spend: the This Month total. Tap opens the full page. */
@Composable
fun UpcomingCard(items: List<UpcomingItem>, today: LocalDate, onClick: () -> Unit) {
    val monthTotal = items.filter { Upcoming.isThisMonth(it, today) }.sumOf { it.amount }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(26.dp))
            .clickable { onClick() }.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("UPCOMING", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("This Month", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(amt(monthTotal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text("Tap to see all", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The full Upcoming page, shown as a full-screen dialog from the Home card. */
@Composable
fun UpcomingPage(items: List<UpcomingItem>, today: LocalDate, onClose: () -> Unit) {
    val sum = rememberSum()
    SumBackHandler(sum)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Upcoming", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                    Text("Tap an amount to sum it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val month = items.filter { Upcoming.isThisMonth(it, today) }
                    val later = items.filter { Upcoming.isLater(it, today) }
                    Section("This Month", month, today, sum)
                    if (later.isNotEmpty()) {
                        Text("Later", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        later.groupBy { YearMonth.from(it.date) }.toSortedMap().forEach { (ym, list) ->
                            Section(MONTH_TITLE.format(ym), list, today, sum)
                        }
                    }
                    Text("Credit bills are the unpaid amounts per card and pay date. Recurring payments come from the Plan page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(80.dp))
                }
                SumBar(sum, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, list: List<UpcomingItem>, today: LocalDate, sum: SumState) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .clickable { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text((if (open) "\u25BE " else "\u25B8 ") + title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(amt(list.sumOf { it.amount }), fontWeight = FontWeight.Bold)
    }
    if (open) {
        if (list.isEmpty()) Text("Nothing", style = MaterialTheme.typography.bodySmall)
        list.forEach { i ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(i.label, fontWeight = FontWeight.SemiBold)
                    Text(dayText(i.date, today) + if (i.recurring) " \u2022 recurring" else " \u2022 credit bill", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SumAmount(amt(i.amount), i.date.toString() + "|" + i.label + "|" + i.recurring, sum, i.amount, MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
