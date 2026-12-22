package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One row on the Home archive page: an archived transaction, whichever type it came from. */
data class ArchRow(
    val key: String, val type: String, val date: String, val title: String,
    val detail: String, val amountText: String,
    val onUnarchive: () -> Unit, val onOpen: () -> Unit
)

/** The built-in colour of a transaction type, unless he picked another one for it. */
fun typeColorOf(colors: Map<String, Int>, type: String): Color {
    val custom = colors[type] ?: 0
    if (custom != 0) return Color(custom)
    return when (type) { "CREDIT" -> C_CREDIT; "DEBIT" -> C_DEBIT; else -> C_CASH }
}

/** Ink that stays readable on a colour he picked. */
fun inkOn(c: Color): Color = if (c.luminance() > 0.45f) Color(0xFF1B1B1B) else Color.White

/** "All (n) / Credit (n) / Debit (n) / Cash (n)". A type's dot opens the colour picker. */
@Composable
fun TypeChips(
    selected: String,
    counts: Map<String, Int>,
    colors: Map<String, Int>,
    onSelect: (String) -> Unit,
    onColorsChanged: () -> Unit = {}
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var paletteFor by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TypeChip("All", counts.values.sum(), null, null, selected == "ALL") { onSelect("ALL") }
        listOf("CREDIT" to "Credit", "DEBIT" to "Debit", "CASH" to "Cash").forEach { (key, label) ->
            TypeChip(
                label, counts[key] ?: 0, typeColorOf(colors, key),
                { paletteFor = key }, selected == key
            ) { onSelect(key) }
        }
    }
    paletteFor?.let { t ->
        TypeColourDialog(
            type = t,
            current = colors[t] ?: 0,
            onPick = { c ->
                Prefs.setTypeColor(ctx, t, c)
                paletteFor = null
                onColorsChanged()
            },
            onDismiss = { paletteFor = null }
        )
    }
}

@Composable
private fun TypeChip(
    label: String, count: Int, dot: Color?, onDot: (() -> Unit)?, selected: Boolean, onClick: () -> Unit
) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) {
            Box(Modifier.size(16.dp).clickable(enabled = onDot != null) { onDot?.invoke() }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(dot, RoundedCornerShape(5.dp)))
            }
            Spacer(Modifier.width(6.dp))
        }
        Text(
            "$label ($count)",
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge, maxLines = 1
        )
    }
}

/** The same palette and wheel as a mark, but stored per transaction type. */
@Composable
private fun TypeColourDialog(
    type: String, current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val title = when (type) { "CREDIT" -> "Credit colour"; "DEBIT" -> "Debit colour"; else -> "Cash colour" }
    val cur = current.takeIf { it != 0 } ?: typeColorOf(emptyMap(), type).toArgb()
    var slots by remember { mutableStateOf(Prefs.markPalette(ctx)) }
    var editSlot by remember { mutableStateOf<Int?>(null) }
    var wheel by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.take(4).forEachIndexed { i, c -> MarkSwatch(c, cur == c, { onPick(c) }, { editSlot = i }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.drop(4).forEachIndexed { j, c -> MarkSwatch(c, cur == c, { onPick(c) }, { editSlot = j + 4 }) }
                    Box(
                        Modifier.size(42.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.ui.graphics.Brush.sweepGradient(MARK_WHEEL_COLORS))
                            .clickable { wheel = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (current != 0 && !slots.contains(current)) {
                            Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(current)))
                        }
                    }
                }
                Text(
                    "Long press a colour to change it.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
    val slot = editSlot
    if (slot != null) {
        ColourSheet(
            initial = slots.getOrElse(slot) { MARK_RED },
            onPick = { c ->
                val next = slots.toMutableList()
                if (slot in next.indices) next[slot] = c
                Prefs.setMarkPalette(ctx, next)
                slots = next
                editSlot = null
            },
            onDismiss = { editSlot = null }
        )
    }
    if (wheel) {
        ColourSheet(initial = cur, onPick = { c -> onPick(c); wheel = false }, onDismiss = { wheel = false })
    }
}

/** Everything archived, all three types in one page, with a search and a type filter. */
@Composable
fun ArchivedPage(
    rows: List<ArchRow>,
    colors: Map<String, Int>,
    onColorsChanged: () -> Unit,
    onBack: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("ALL") }
    val counts = mapOf(
        "CREDIT" to rows.count { it.type == "CREDIT" },
        "DEBIT" to rows.count { it.type == "DEBIT" },
        "CASH" to rows.count { it.type == "CASH" }
    )
    val s = q.trim().lowercase()
    val shown = rows.filter { r ->
        (type == "ALL" || r.type == type) && (
            s.isEmpty() || r.title.lowercase().contains(s) ||
                r.detail.lowercase().contains(s) || r.amountText.lowercase().contains(s)
            )
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ArchiveHeader("Archived", onBack)
        OutlinedTextField(
            value = q, onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search archived") },
            trailingIcon = { if (q.isNotEmpty()) TextButton(onClick = { q = "" }) { Text("Clear") } }
        )
        TypeChips(type, counts, colors, { type = it }, onColorsChanged)
        if (shown.isEmpty()) {
            Text(
                if (rows.isEmpty()) "Nothing archived yet. Swipe a transaction and tap Archive."
                else "Nothing matches here.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val years = shown.groupBy { it.date.take(4) }
            val yKeys = years.keys.sortedDescending()
            val yTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
            val mTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
            yKeys.forEach { y ->
                val yl = years[y]!!
                val yOpen = yTog[y] ?: (y == yKeys.first())
                ArchiveBar(yOpen, y, yl.size, 0.dp, 0.dp) { yTog[y] = !yOpen }
                if (yOpen) {
                    val months = yl.groupBy { it.date.take(7) }
                    months.keys.sortedDescending().forEach { m ->
                        val ml = months[m]!!
                        val mOpen = mTog[m] ?: false
                        ArchiveBar(mOpen, monthLabel(m), ml.size, 10.dp, 8.dp) { mTog[m] = !mOpen }
                        if (mOpen) ml.forEach { r ->
                            androidx.compose.runtime.key(r.key) {
                                // Rows share the month's line, inset from the year above them.
                                ArchCard(r, typeColorOf(colors, r.type), Modifier.padding(start = 10.dp, end = 8.dp))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** "Dec 2026" from a "2026-12" key. */
private fun monthLabel(key: String): String = runCatching {
    java.time.YearMonth.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.ENGLISH))
}.getOrDefault(key)

@Composable
private fun ArchCard(r: ArchRow, dot: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
            .clickable { r.onOpen() }.padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(dot, RoundedCornerShape(5.dp)))
            Text("  " + r.title, fontWeight = FontWeight.SemiBold)
        }
        Text(r.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = r.onUnarchive) { Text("Unarchive", color = MaterialTheme.colorScheme.primary) }
    }
}
