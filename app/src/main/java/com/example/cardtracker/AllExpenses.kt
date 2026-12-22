package com.example.cardtracker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/* ---------------------------------------------------------------------------------------------
 * Small vector icons. The app draws its own icons (see EyeIcon) instead of pulling in an icon
 * library, so these follow the same Canvas style.
 * ------------------------------------------------------------------------------------------- */

/** Three lines, each with a dot in front: the History button's list icon. */
@Composable
fun ListIcon(tint: Color, sizeDp: Int = 18) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2f / 24f
        listOf(0.26f, 0.5f, 0.74f).forEach { y ->
            drawCircle(tint, radius = w * 0.055f, center = Offset(0.17f * w, y * h))
            drawLine(tint, Offset(0.34f * w, y * h), Offset(0.87f * w, y * h), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

/** Three sliders with a ring on each: the filter icon of the collapsed pill. */
@Composable
fun SlidersIcon(tint: Color, sizeDp: Int = 18) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2f / 24f
        val ring = w * 0.16f
        listOf(0.24f to 0.34f, 0.5f to 0.66f, 0.76f to 0.44f).forEach { (y, x) ->
            val cy = y * h
            val cx = x * w
            drawLine(tint, Offset(0.1f * w, cy), Offset(cx - ring, cy), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(cx + ring, cy), Offset(0.9f * w, cy), strokeWidth = sw, cap = StrokeCap.Round)
            drawCircle(tint, radius = ring, center = Offset(cx, cy), style = Stroke(width = sw))
        }
    }
}

/** A filled bookmark, the mark indicator on a marked row and inside the filter pill. */
@Composable
fun BookmarkIcon(color: Color, sizeDp: Int = 15) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(0.27f * w, 0.13f * h)
            lineTo(0.73f * w, 0.13f * h)
            lineTo(0.73f * w, 0.87f * h)
            lineTo(0.5f * w, 0.66f * h)
            lineTo(0.27f * w, 0.87f * h)
            close()
        }
        drawPath(p, color)
    }
}

/** A chevron: points right when [right], down when [down], up when neither. */
@Composable
fun ChevronIcon(tint: Color, right: Boolean = false, down: Boolean = false, sizeDp: Int = 16) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2.2f / 24f
        when {
            right -> {
                drawLine(tint, Offset(0.38f * w, 0.22f * h), Offset(0.64f * w, 0.5f * h), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(0.64f * w, 0.5f * h), Offset(0.38f * w, 0.78f * h), strokeWidth = sw, cap = StrokeCap.Round)
            }
            down -> {
                drawLine(tint, Offset(0.22f * w, 0.38f * h), Offset(0.5f * w, 0.64f * h), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(0.5f * w, 0.64f * h), Offset(0.78f * w, 0.38f * h), strokeWidth = sw, cap = StrokeCap.Round)
            }
            else -> {
                drawLine(tint, Offset(0.22f * w, 0.62f * h), Offset(0.5f * w, 0.36f * h), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(0.5f * w, 0.36f * h), Offset(0.78f * w, 0.62f * h), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
    }
}

/** Four corner brackets: open the note full screen. */
@Composable
fun CornerBracketsIcon(tint: Color, sizeDp: Int = 18) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2f / 24f
        val a = 0.2f
        val b = 0.8f
        val l = 0.24f
        // top left
        drawLine(tint, Offset(a * w, (a + l) * h), Offset(a * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(a * w, a * h), Offset((a + l) * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        // top right
        drawLine(tint, Offset((b - l) * w, a * h), Offset(b * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(b * w, a * h), Offset(b * w, (a + l) * h), strokeWidth = sw, cap = StrokeCap.Round)
        // bottom left
        drawLine(tint, Offset(a * w, (b - l) * h), Offset(a * w, b * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(a * w, b * h), Offset((a + l) * w, b * h), strokeWidth = sw, cap = StrokeCap.Round)
        // bottom right
        drawLine(tint, Offset((b - l) * w, b * h), Offset(b * w, b * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(b * w, b * h), Offset(b * w, (b - l) * h), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

/** A plain left arrow, used by the full screen note editor. */
@Composable
fun BackArrowIcon(tint: Color, sizeDp: Int = 22) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2.2f / 24f
        drawLine(tint, Offset(0.22f * w, 0.5f * h), Offset(0.8f * w, 0.5f * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(0.22f * w, 0.5f * h), Offset(0.46f * w, 0.26f * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(0.22f * w, 0.5f * h), Offset(0.46f * w, 0.74f * h), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

/* ---------------------------------------------------------------------------------------------
 * Pure helpers, kept free of Android so they are unit tested.
 * ------------------------------------------------------------------------------------------- */

/** The name a filter shows: All, Credit, Debit or Cash. */
fun historyFilterLabel(type: String): String = when (type) {
    "CREDIT" -> "Credit"
    "DEBIT" -> "Debit"
    "CASH" -> "Cash"
    else -> "All"
}

/** The line under the filters: "128 expenses", "3 marked debits". */
fun historyCountLabel(count: Int, type: String, marked: Boolean): String {
    val one = count == 1
    if (type == "ALL") return "$count " + (if (marked) "marked " else "") + (if (one) "expense" else "expenses")
    val t = historyFilterLabel(type).lowercase()
    return if (marked) "$count marked $t" + (if (one) "" else "s") else "$count $t " + (if (one) "expense" else "expenses")
}

/** "2026-12" as "Dec 2026". */
fun historyMonthLabel(key: String): String = runCatching {
    java.time.YearMonth.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.ENGLISH))
}.getOrDefault(key)

/** "2026-12-21" as "21 Dec". */
fun historyDayLabel(date: String): String = runCatching {
    java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))
}.getOrDefault(date)

/** A stable key for a combined row. */
fun histKey(t: Tx): String = t.purchase?.let { "P" + it.id } ?: ("E" + (t.expense?.id ?: 0))

/* ---------------------------------------------------------------------------------------------
 * The page itself.
 * ------------------------------------------------------------------------------------------- */

/**
 * Every expense of every month, from the History button in the month dialog. One collapsing filter
 * row, a search field, then the rows grouped by year and month with a total on each month.
 */
@Composable
fun AllExpensesPage(
    txs: List<Tx>,
    typeColors: Map<String, Int>,
    markColors: Map<String, Int>,
    onOpen: (Tx) -> Unit,
    onBack: () -> Unit
) {
    var q by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("ALL") }
    var marked by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val s = q.trim().lowercase()
    val shown = txs.filter { t ->
        val isMarked = t.purchase?.flagged == true || t.expense?.flagged == true
        (type == "ALL" || t.type == type) && (!marked || isMarked) && (
            s.isEmpty() || t.title.lowercase().contains(s) || t.category.lowercase().contains(s) ||
                historyFilterLabel(t.type).lowercase().contains(s) || t.date.contains(s) ||
                money(t.amount).contains(s)
            )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { onBack() }, contentAlignment = Alignment.Center) {
                BackArrowIcon(MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "All expenses", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 1, modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
            EyeButton()
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search all expenses") },
            trailingIcon = { if (q.isNotEmpty()) TextButton(onClick = { q = "" }) { Text("Clear") } }
        )
        FilterRow(
            type = type, marked = marked, open = open,
            onOpen = { open = it }, onType = { type = it; open = false }, onMarked = { marked = !marked }
        )
        Text(historyCountLabel(shown.size, type, marked), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (shown.isEmpty()) {
            Text(
                if (txs.isEmpty()) "No expenses yet." else "Nothing matches here.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val byYear = shown.groupBy { it.date.take(4) }
            byYear.keys.sortedDescending().forEach { y ->
                Text(y, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val byMonth = byYear[y]!!.groupBy { it.date.take(7) }
                byMonth.keys.sortedDescending().forEach { m ->
                    val list = byMonth[m]!!.sortedByDescending { it.date }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(historyMonthLabel(m), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("EGP " + amt(list.sumOf { it.amount }), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    list.forEach { t ->
                        key(histKey(t)) {
                            val markedRow = t.purchase?.flagged == true || t.expense?.flagged == true
                            HistoryRow(
                                t = t,
                                dot = typeColorOf(typeColors, t.type),
                                marked = markedRow,
                                markColor = Color(markColors[histKey(t)] ?: MARK_RED),
                                onOpen = { onOpen(t) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(
    type: String, marked: Boolean, open: Boolean,
    onOpen: (Boolean) -> Unit, onType: (String) -> Unit, onMarked: () -> Unit
) {
    Box(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = !open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            Row(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onOpen(true) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SlidersIcon(MaterialTheme.colorScheme.onSurface, 16)
                    Spacer(Modifier.width(8.dp))
                    Text(historyFilterLabel(type), style = MaterialTheme.typography.labelLarge)
                    if (marked) {
                        Spacer(Modifier.width(6.dp))
                        BookmarkIcon(MaterialTheme.colorScheme.primary, 14)
                    }
                    Spacer(Modifier.width(6.dp))
                    ChevronIcon(MaterialTheme.colorScheme.onSurfaceVariant, right = true, sizeDp = 14)
                }
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL", "DEBIT", "CASH", "CREDIT").forEach { k ->
                        Pill(historyFilterLabel(k), k == type) { onType(k) }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(22.dp))
                        .background(if (marked) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .border(1.dp, if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                        .clickable { onMarked() }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BookmarkIcon(if (marked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, 14)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Marked", style = MaterialTheme.typography.labelLarge,
                        color = if (marked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(22.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun HistoryRow(t: Tx, dot: Color, marked: Boolean, markColor: Color, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp).background(dot.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(11.dp).background(dot, CircleShape))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (marked) {
                    Spacer(Modifier.width(6.dp))
                    BookmarkIcon(markColor, 14)
                }
            }
            Text(
                historyFilterLabel(t.type) + " \u00B7 " + historyDayLabel(t.date),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Text("-EGP " + amt(t.amount), fontWeight = FontWeight.Bold)
    }
}
