package com.example.cardtracker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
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

/** A filled bookmark, the mark indicator on a marked row and inside the marked filter chip. */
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

/** A chevron: right when [right], left when [left], down when [down], up when neither. */
@Composable
fun ChevronIcon(tint: Color, right: Boolean = false, left: Boolean = false, down: Boolean = false, sizeDp: Int = 16) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 2.2f / 24f
        when {
            right -> {
                drawLine(tint, Offset(0.38f * w, 0.22f * h), Offset(0.64f * w, 0.5f * h), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(0.64f * w, 0.5f * h), Offset(0.38f * w, 0.78f * h), strokeWidth = sw, cap = StrokeCap.Round)
            }
            left -> {
                drawLine(tint, Offset(0.62f * w, 0.22f * h), Offset(0.36f * w, 0.5f * h), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(0.36f * w, 0.5f * h), Offset(0.62f * w, 0.78f * h), strokeWidth = sw, cap = StrokeCap.Round)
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
        drawLine(tint, Offset(a * w, (a + l) * h), Offset(a * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(a * w, a * h), Offset((a + l) * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset((b - l) * w, a * h), Offset(b * w, a * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(b * w, a * h), Offset(b * w, (a + l) * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(a * w, (b - l) * h), Offset(a * w, b * h), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(tint, Offset(a * w, b * h), Offset((a + l) * w, b * h), strokeWidth = sw, cap = StrokeCap.Round)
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

/** Whether a combined row carries a mark. */
fun histMarked(t: Tx): Boolean = t.purchase?.flagged == true || t.expense?.flagged == true

/* ---------------------------------------------------------------------------------------------
 * The mark colour palette, shared with the Marked page so there is one implementation of it.
 * ------------------------------------------------------------------------------------------- */

@Composable
fun MarkColourEditor(rowKey: String?, colors: Map<String, Int>, onPick: (String, Int) -> Unit, onDismiss: () -> Unit) {
    if (rowKey == null) return
    val ctx = LocalContext.current
    var slots by remember { mutableStateOf(Prefs.markPalette(ctx)) }
    var editSlot by remember(rowKey) { mutableStateOf<Int?>(null) }
    var wheel by remember(rowKey) { mutableStateOf(false) }
    val cur = colors[rowKey] ?: MARK_RED
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.take(4).forEachIndexed { i, c ->
                        MarkSwatch(c, cur == c, { onPick(rowKey, c) }, { editSlot = i })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.drop(4).forEachIndexed { j, c ->
                        MarkSwatch(c, cur == c, { onPick(rowKey, c) }, { editSlot = j + 4 })
                    }
                    // Eighth slot: the wheel, which opens the sheet on this row's colour.
                    Box(
                        Modifier.size(42.dp).clip(CircleShape)
                            .background(Brush.sweepGradient(MARK_WHEEL_COLORS))
                            .clickable { wheel = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!slots.contains(cur)) Box(Modifier.size(18.dp).clip(CircleShape).background(Color(cur)))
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
        ColourSheet(initial = cur, onPick = { c -> onPick(rowKey, c); wheel = false }, onDismiss = { wheel = false })
    }
}

/* ---------------------------------------------------------------------------------------------
 * The page itself.
 * ------------------------------------------------------------------------------------------- */

/**
 * Every expense of every month, from the History button in the month dialog. Two independent
 * filter rows (type, then marked), a search field, then the rows grouped the way the Archived page
 * groups them: year bars and month bars, newest year open, months closed until he opens them.
 */
@Composable
fun AllExpensesPage(
    txs: List<Tx>,
    typeColors: Map<String, Int>,
    markColors: Map<String, Int>,
    sum: SumState? = null,
    onMarkColorsChanged: () -> Unit,
    onOpen: (Tx) -> Unit,
    onFlag: (Tx) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    if (sum != null) SumBackHandler(sum)
    var q by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("ALL") }
    var markedOn by remember { mutableStateOf(false) }
    var markColour by remember { mutableStateOf<Int?>(null) }
    var archivedOnly by remember { mutableStateOf(false) }
    var typeOpen by remember { mutableStateOf(false) }
    var markedOpen by remember { mutableStateOf(false) }
    var paletteFor by remember { mutableStateOf<String?>(null) }

    val markedRows = txs.filter { histMarked(it) }
    val markedTotal = markedRows.size
    val colourCounts = markedRows.groupBy { markColors[histKey(it)] ?: MARK_RED }
        .toList().sortedByDescending { it.second.size }

    val s = q.trim().lowercase()
    val shown = txs.filter { t ->
        val colourOk = !markedOn ||
            (histMarked(t) && (markColour == null || (markColors[histKey(t)] ?: MARK_RED) == markColour))
        (type == "ALL" || t.type == type) && colourOk && (!archivedOnly || t.isArchived()) && (
            s.isEmpty() || t.title.lowercase().contains(s) || t.category.lowercase().contains(s) ||
                historyFilterLabel(t.type).lowercase().contains(s) || t.date.contains(s) ||
                money(t.amount).contains(s)
            )
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable { onBack() }, contentAlignment = Alignment.Center) {
                    BackArrowIcon(MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    "All Expenses", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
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

            // Type filter on the left, folding only on its own chevron; the archived toggle stays
            // pinned on the right in both states and is independent of the type.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    CollapsibleFilterRow(open = typeOpen, onOpen = { typeOpen = it }, collapsed = {
                        Row { FilterPill(icon = { SlidersIcon(MaterialTheme.colorScheme.onSurface, 16) }, label = historyFilterLabel(type)) { typeOpen = true } }
                    }) {
                        listOf("ALL", "CREDIT", "DEBIT", "CASH").forEach { k ->
                            SelectablePill(historyFilterLabel(k), k == type) { type = k }
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                ArchivedPill(archivedOnly) { archivedOnly = !archivedOnly }
            }

            // Marked filter: its own row, the bookmark chip first, then one chip per mark colour in use.
            CollapsibleFilterRow(open = markedOpen, onOpen = { markedOpen = it }, collapsed = {
                FilterPill(
                    icon = {
                        if (markedOn && markColour != null) Box(Modifier.size(10.dp).background(Color(markColour!!), CircleShape))
                        else BookmarkIcon(MaterialTheme.colorScheme.onSurface, 14)
                    },
                    label = "Marked ($markedTotal)"
                ) { markedOpen = true }
            }) {
                MarkChip(
                    dot = null, count = markedTotal, selected = markedOn && markColour == null,
                    onClick = {
                        if (markedOn && markColour == null) { markedOn = false } else { markedOn = true; markColour = null }
                    }
                )
                colourCounts.forEach { (c, list) ->
                    MarkChip(
                        dot = Color(c), count = list.size, selected = markedOn && markColour == c,
                        onClick = {
                            if (markedOn && markColour == c) markColour = null else { markedOn = true; markColour = c }
                        }
                    )
                }
            }

            Text(
                historyCountLabel(shown.size, type, markedOn),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (shown.isEmpty()) {
                Text(
                    if (txs.isEmpty()) "No expenses yet." else "Nothing matches here.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val byYear = shown.groupBy { it.date.take(4) }
                val yKeys = byYear.keys.sortedDescending()
                val yTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
                val mTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
                yKeys.forEach { y ->
                    val yl = byYear[y]!!
                    val yOpen = yTog[y] ?: (y == yKeys.first())
                    ArchiveBar(yOpen, y, yl.size, 0.dp, 0.dp) { yTog[y] = !yOpen }
                    if (yOpen) {
                        val months = yl.groupBy { it.date.take(7) }
                        months.keys.sortedDescending().forEach { m ->
                            val ml = months[m]!!
                            val mOpen = mTog[m] ?: false
                            ArchiveBar(
                                mOpen, historyMonthLabel(m), ml.size, 10.dp, 8.dp,
                                trailing = "EGP " + amt(ml.sumOf { it.amount })
                            ) { mTog[m] = !mOpen }
                            if (mOpen) ml.sortedByDescending { it.date }.forEach { t ->
                                key(histKey(t)) {
                                    HistoryRow(
                                        t = t,
                                        dot = typeColorOf(typeColors, t.type),
                                        marked = histMarked(t),
                                        markColor = Color(markColors[histKey(t)] ?: MARK_RED),
                                        onOpen = { onOpen(t) },
                                        onDot = { paletteFor = histKey(t) },
                                    onFlag = { onFlag(t) },
                                        sum = sum,
                                        modifier = Modifier.padding(start = 10.dp, end = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sum != null && sum.picked.isNotEmpty()) SumBar(sum, Modifier.padding(bottom = 12.dp))
    }

    MarkColourEditor(
        rowKey = paletteFor,
        colors = markColors,
        onPick = { k, c ->
            Prefs.setMarkColor(ctx, k, c)
            paletteFor = null
            onMarkColorsChanged()
        },
        onDismiss = { paletteFor = null }
    )
}

/** One filter row: a single pill when closed, its chips plus a fold chevron when open. */
@Composable
private fun CollapsibleFilterRow(
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    collapsed: @Composable () -> Unit,
    chips: @Composable RowScope.() -> Unit
) {
    Box(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = !open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            Row(Modifier.fillMaxWidth()) { collapsed() }
        }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = chips
                )
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(32.dp).clickable { onOpen(false) }, contentAlignment = Alignment.Center) {
                    ChevronIcon(MaterialTheme.colorScheme.onSurfaceVariant, left = true, sizeDp = 16)
                }
            }
        }
    }
}

/** The closed filter row: one pill with an icon, the active filter name and a right chevron. */
@Composable
private fun FilterPill(icon: @Composable () -> Unit, label: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(6.dp))
        ChevronIcon(MaterialTheme.colorScheme.onSurfaceVariant, right = true, sizeDp = 14)
    }
}

/** The archived toggle: same height, radius and padding as a type pill, no chevron. */
@Composable
private fun ArchivedPill(on: Boolean, onClick: () -> Unit) {
    val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.clip(RoundedCornerShape(22.dp))
            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArchiveIcon(fg, 13)
        Spacer(Modifier.width(6.dp))
        Text("Archived", style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** One type chip: All, Credit, Debit or Cash. */
@Composable
private fun SelectablePill(label: String, selected: Boolean, onClick: () -> Unit) {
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

/** One chip of the marked row: the bookmark chip when [dot] is null, else a mark colour chip. */
@Composable
private fun MarkChip(dot: Color?, count: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot == null) BookmarkIcon(MaterialTheme.colorScheme.onSurface, 13)
        else Box(Modifier.size(10.dp).background(dot, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("$count", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun HistoryRow(
    t: Tx, dot: Color, marked: Boolean, markColor: Color,
    onOpen: () -> Unit, onDot: () -> Unit, onFlag: () -> Unit, sum: SumState? = null, modifier: Modifier = Modifier
) {
    // The same swipe the Home list uses: drag right to mark or unmark, tap the row to open it, and the
    // amount keeps its own tap for the running sum. There is no trash gesture on this page.
    Box(modifier) {
        SwipeTxRow(flagged = marked, onClick = onOpen, onTrash = null, onFlag = onFlag, flagColor = markColor) {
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
                        // The mark's colour dot: tapping it opens the same palette the Marked page uses.
                        Box(Modifier.size(22.dp).clickable { onDot() }, contentAlignment = Alignment.Center) {
                            BookmarkIcon(markColor, 15)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        historyFilterLabel(t.type) + " \u00B7 " + historyDayLabel(t.date),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (t.isArchived()) {
                        Spacer(Modifier.width(5.dp))
                        ArchiveIcon(MaterialTheme.colorScheme.onSurfaceVariant, 12)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            SumAmount(amt(t.amount), histKey(t), sum, t.amount, MaterialTheme.colorScheme.onSurface)
        }
    }
}
