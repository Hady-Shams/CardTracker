package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Rows picked for a running sum on one list. One instance per list, never shared, so a sum on
 * one screen cannot carry to another. Holds the amount with the row key, so the total needs
 * nothing but this state.
 */
class SumState {
    val picked = mutableStateMapOf<String, Double>()
    val total: Double get() = picked.values.sum()
    val count: Int get() = picked.size

    fun toggle(key: String, amount: Double) {
        if (picked.remove(key) == null) picked[key] = amount
    }

    fun clear() = picked.clear()
}

@Composable
fun rememberSum(): SumState = remember { SumState() }

/** Back cancels the sum instead of leaving the page. Only enabled while something is picked. */
@Composable
fun SumBackHandler(sum: SumState) {
    androidx.activity.compose.BackHandler(enabled = sum.picked.isNotEmpty()) { sum.clear() }
}

/** The amount of a row: tap adds it to the running sum, tap again removes it. */
@Composable
fun SumAmount(text: String, key: String, sum: SumState?, amount: Double, color: Color, bold: Boolean = true) {
    val on = sum != null && sum.picked.containsKey(key)
    val mod = if (sum == null) Modifier else Modifier
        .clip(RoundedCornerShape(8.dp))
        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
        .clickable { sum.toggle(key, amount) }
        .padding(horizontal = 5.dp, vertical = 2.dp)
    Text(
        text, maxLines = 1, softWrap = false,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = color, modifier = mod
    )
}

/** The running sum bar: how many rows are picked and their total, with a clear button. */
@Composable
fun SumBar(sum: SumState, modifier: Modifier = Modifier) {
    if (sum.picked.isEmpty()) return
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${sum.count} selected", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.weight(1f))
        Text(money(sum.total), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Text(
            "\u2715", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { sum.clear() }.padding(4.dp)
        )
    }
}
