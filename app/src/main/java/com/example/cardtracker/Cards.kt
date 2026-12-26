package com.example.cardtracker

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun num(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
private fun whole(v: Double) = amt(v)

val DEBIT_COLORS = listOf(0xFF2F7BFF.toInt(), 0xFFF26B3A.toInt(), 0xFF4CC9A0.toInt(), 0xFFF7B731.toInt(), 0xFFB39DDB.toInt())
val CREDIT_GRADS = listOf(0xFF6D5CFF, 0xFF00C2A8, 0xFF8A5CFF, 0xFF0E7A8C)

fun debitBalance(c: DebitCard, deposits: List<DebitDeposit>, expenses: List<Expense>, transfers: List<Transfer> = emptyList()): Double =
    debitBalanceOf(c, deposits, expenses, transfers)

@Composable
fun CardsSwitch(active: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)).padding(3.dp)) {
        listOf("Credit", "Debit", "Cash", "Invest").forEachIndexed { i, l ->
            Box(
                Modifier.weight(1f).background(if (i == active) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(21.dp))
                    .clickable { onChange(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(l, fontWeight = if (i == active) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Wallet-style card visual. */
@Composable
fun WalletCardVisual(
    title: String, last4: String?, badge: String?, leftLabel: String, leftValue: String,
    rightLabel: String, rightValue: String, ratio: Float?, footer: String, c1: Color, modifier: Modifier = Modifier,
    footer2: String = "", footer2Color: Color = Color(0xFFE8E8EE), action: Pair<String, () -> Unit>? = null,
    statementAmount: String? = null, statementMinimum: String? = null, statementPoints: String? = null,
    statementLine: String = "", statementDueShort: String = "", creditText: String = ""
) {
    val c2 = if (c1 == Color(0xFF6D5CFF)) Color(0xFF00C2A8) else Color(c1.red * 0.45f, c1.green * 0.45f, c1.blue * 0.45f, 1f)
    Column(
        modifier.fillMaxWidth().background(Brush.linearGradient(listOf(c1, c2)), RoundedCornerShape(26.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (last4 != null) Text("**** $last4", color = Color.White, fontSize = 12.sp)
                if (badge != null) Text(badge, color = Color(0xFF3B2E00), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp).background(Color(0xFFF7D07A), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
        Box(Modifier.width(38.dp).height(28.dp).background(Color(0xFFF7D07A), RoundedCornerShape(8.dp)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Column {
                Text(leftLabel, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                Text(leftValue, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 1)
            }
            if (rightLabel.isNotEmpty()) Column(horizontalAlignment = Alignment.End) {
                Text(rightLabel, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                Text(rightValue, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            }
        }
        // Overpayment credit sitting on the card: shown only when there is some.
        if (creditText.isNotEmpty()) Text(creditText, color = Color(0xFFE8E8EE), fontSize = 10.sp, maxLines = 1)
        if (ratio != null) {
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x55000000), RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth(ratio.coerceIn(0.02f, 1f)).height(8.dp).background(Color(0xFFF7D07A), RoundedCornerShape(4.dp)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(footer, color = Color(0xFFE8E8EE), fontSize = 10.sp)
                if (footer2.isNotEmpty()) Text(footer2, color = footer2Color, fontSize = 10.sp, fontWeight = if (footer2Color != Color(0xFFE8E8EE)) FontWeight.Bold else FontWeight.Normal)
            }
            if (action != null) Box(
                Modifier.background(Color(0xFFF7D07A), RoundedCornerShape(14.dp)).clickable { action.second() }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text(action.first, color = Color(0xFF3B2E00), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }
        // The statement the bank sent for this card, once there is one. It starts as one row, so every
        // card keeps the same height; swiping the row up opens the block and swiping down closes it.
        if (statementAmount != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x33FFFFFF)))
            var statementOpen by remember { mutableStateOf(false) }
            var dragSoFar by remember { mutableStateOf(0f) }
            Column(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragSoFar = 0f },
                        onDragCancel = { dragSoFar = 0f },
                        onDragEnd = {
                            // Down opens, up closes.
                            if (dragSoFar > 24f) statementOpen = true else if (dragSoFar < -24f) statementOpen = false
                            dragSoFar = 0f
                        }
                    ) { _, dy -> dragSoFar += dy }
                }
            ) {
                if (!statementOpen) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Statement", color = Color(0xFFE8E8EE), fontSize = 10.sp, maxLines = 1)
                        Spacer(Modifier.width(10.dp))
                        Text(statementAmount, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        if (statementDueShort.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text("\u00B7 due " + statementDueShort, color = Color(0xFFE8E8EE), fontSize = 10.sp, maxLines = 1)
                        }
                        Spacer(Modifier.weight(1f))
                        // Tap the chevron to open; it stays in the open block and closes it again.
                        Box(Modifier.size(24.dp).clickable { statementOpen = true }, contentAlignment = Alignment.Center) {
                            ChevronIcon(Color(0xFFE8E8EE), right = true, sizeDp = 14)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text("Statement", color = Color(0xFFE8E8EE), fontSize = 9.sp, maxLines = 1)
                            Text(statementAmount, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Minimum", color = Color(0xFFE8E8EE), fontSize = 9.sp, maxLines = 1)
                            Text(statementMinimum ?: "-", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Points", color = Color(0xFFE8E8EE), fontSize = 9.sp, maxLines = 1)
                            Text(statementPoints ?: "-", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(statementLine, color = Color(0xFFE8E8EE), fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Box(Modifier.size(24.dp).clickable { statementOpen = false }, contentAlignment = Alignment.Center) {
                            ChevronIcon(Color(0xFFE8E8EE), right = true, sizeDp = 14)
                        }
                    }
                }
            }
        }
    }
}

/** "November 2026 statement, due 27 Dec" from what the bank last sent for this card. */
fun statementLineOf(card: Card): String {
    val month = card.statementMonth?.let {
        runCatching { java.time.YearMonth.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)) }.getOrNull()
    }
    val due = card.statementDue?.let {
        runCatching { java.time.LocalDate.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) }.getOrNull()
    }
    return when {
        month != null && due != null -> "$month statement, due $due"
        month != null -> "$month statement"
        due != null -> "Statement due $due"
        else -> ""
    }
}

/** Points with a thousands comma, Western digits. */
fun pointsLabel(v: Int): String = String.format(java.util.Locale.US, "%,d", v)

@Composable
fun PagerDots(count: Int, current: Int) {
    if (count < 2) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            Box(Modifier.padding(horizontal = 3.dp).size(if (i == current) 8.dp else 6.dp)
                .background(if (i == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
        }
    }
}


/** One row in a Debit/Cash transactions list or the Archive screen. kind: 0 normal, 1 money in, 2 transfer. */
data class TxLine(
    val date: String, val name: String, val amountText: String, val amountNum: Double, val kind: Int, val archived: Boolean,
    val subSuffix: String = "", val key: String = "", val rank: Double = 0.0, val tie: Double = 0.0,
    val flagged: Boolean = false, val chip: String = "", val chipColor: Int = 0,
    val onArchive: (() -> Unit)? = null, val onTrash: (() -> Unit)? = null, val onFlag: (() -> Unit)? = null,
    val onClick: () -> Unit
) {
    /** Effective order key: manual drag rank when set, else date + tiebreak. */
    fun eff(): Double = if (rank != 0.0) rank else runCatching { java.time.LocalDate.parse(date).toEpochDay().toDouble() + tie }.getOrDefault(0.0)
}

/** Rank that places a dragged item between its new neighbors (indices in display order). desc = newest first. */
fun movedRank(effs: List<Double>, from: Int, to: Int, desc: Boolean = true): Double {
    val a = effs[to]
    val b = effs.getOrNull(if (to > from) to + 1 else to - 1)
    val down = if (desc) -1.0 else 1.0   // sign of "later in this display order"
    var r = if (b != null) (a + b) / 2.0 else a + down * (if (to > from) 1e-4 else -1e-4)
    if (r == effs[from]) r = a + down * (if (to > from) 1e-6 else -1e-6)
    return r
}

/** Rank between two neighbors in display order (desc = newest first); a null side is an open end. */
fun rankBetween(prev: Double?, next: Double?, desc: Boolean): Double {
    val down = if (desc) -1.0 else 1.0
    return when {
        prev != null && next != null -> (prev + next) / 2.0
        next != null -> next - down * 1e-4
        prev != null -> prev + down * 1e-4
        else -> 0.0
    }
}

/** Tap-and-hold drag that steps one row at a time; the caller clamps the move to its group.
 *  Steps move a local copy instantly; onDrop fires once when the finger lifts so the caller saves one rank.
 *  [stepPx] returns how far the finger must travel for the next step in a direction - the height of the
 *  block being crossed - so jumping a tall block never fires extra steps. Callers must wrap each row in
 *  key(itemId) so the held row keeps its gesture and state while the order changes. */
@Composable
fun ReorderBox(onStep: (Int) -> Unit, onDrop: () -> Unit = {}, stepPx: (Int) -> Float = { 0f }, content: @Composable () -> Unit) {
    var drag by remember { mutableStateOf(0f) }
    var acc by remember { mutableStateOf(0f) }
    var rowPx by remember { mutableStateOf(0f) }
    val fallbackPx = with(LocalDensity.current) { 52.dp.toPx() }
    val curStep by rememberUpdatedState(onStep)
    val curDrop by rememberUpdatedState(onDrop)
    val curStepPx by rememberUpdatedState(stepPx)
    Box(
        Modifier.onSizeChanged { if (it.height > 0) rowPx = it.height.toFloat() }
            .offset { IntOffset(0, drag.toInt()) }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { acc = 0f; drag = 0f },
                    onDragEnd = { acc = 0f; drag = 0f; curDrop() },
                    onDragCancel = { acc = 0f; drag = 0f; curDrop() }
                ) { change, d ->
                    change.consume()
                    acc += d.y
                    var guard = 0
                    while (guard++ < 24) {
                        val dir = if (acc > 0f) 1 else -1
                        val need = curStepPx(dir).takeIf { it > 1f } ?: (if (rowPx > 1f) rowPx else fallbackPx)
                        if (dir == 1 && acc >= need) { curStep(1); acc -= need }
                        else if (dir == -1 && acc <= -need) { curStep(-1); acc += need }
                        else break
                    }
                    drag = acc
                }
            }
    ) { content() }
}

/** Row with swipe actions: right swipe marks, left swipe reveals Archive and Trash buttons. */
@Composable
fun SwipeActionBox(flagged: Boolean, dim: Boolean = false, onArchive: (() -> Unit)?, onTrash: (() -> Unit)?, onFlag: (() -> Unit)?, onClick: () -> Unit, arrangement: Arrangement.Horizontal = Arrangement.SpaceBetween, header: Boolean = false, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    var off by remember { mutableStateOf(0f) }
    var w by remember { mutableStateOf(1) }
    val openPx = with(LocalDensity.current) { 180.dp.toPx() }
    val loPx = if (onArchive != null || onTrash != null) -openPx else 0f
    val hdrBg = androidx.compose.material3.CardDefaults.cardColors().containerColor
    Box(Modifier.fillMaxWidth().then(if (header) Modifier.clip(RoundedCornerShape(12.dp)) else Modifier).onSizeChanged { w = it.width.coerceAtLeast(1) }) {
        if (off < 0f) {
            Row(Modifier.matchParentSize().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp)).padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (onArchive != null) TextButton(onClick = { off = 0f; onArchive() }) { Text(if (dim) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.onErrorContainer) }
                if (onTrash != null) TextButton(onClick = { off = 0f; onTrash() }) { Text("Trash", color = MaterialTheme.colorScheme.error) }
            }
        } else if (off > 0f && onFlag != null) {
            Row(Modifier.matchParentSize().background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                val ready = off > w * 0.55f
                Text(
                    (if (flagged) "Remove mark" else "Mark") + if (ready) "  - release" else "  - keep dragging",
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .offset { IntOffset(off.toInt(), 0) }
                .then(if (header) Modifier.heightIn(min = 48.dp).background(hdrBg) else Modifier)
                .pointerInput(flagged, dim, onArchive != null, onTrash != null, onFlag != null) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                off < -openPx * 0.45f -> off = -openPx
                                else -> {
                                    if (off > w * 0.55f && onFlag != null) onFlag()
                                    off = 0f
                                }
                            }
                        },
                        onDragCancel = { off = 0f },
                        onHorizontalDrag = { change, d -> change.consume(); off = (off + d).coerceIn(loPx, if (onFlag != null) w * 0.9f else 0f) }
                    )
                }
                .clickable { if (off != 0f) off = 0f else onClick() },
            horizontalArrangement = arrangement,
            verticalAlignment = Alignment.CenterVertically
        ) { content() }
    }
}

fun monthTitle(key: String): String = runCatching {
    java.time.YearMonth.parse(key).format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))
}.getOrDefault(key)

@Composable
fun TxRow(l: TxLine, dim: Boolean = false, onStep: ((Int) -> Unit)? = null, onDrop: () -> Unit = {}, sum: SumState? = null, flagColor: Color = FLAG_RED) {
    val row: @Composable () -> Unit = {
        SwipeActionBox(flagged = l.flagged, dim = dim, onArchive = l.onArchive, onTrash = l.onTrash, onFlag = l.onFlag, onClick = l.onClick) {
            val nameCol = if (dim || l.kind == 2) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            val amtCol = when {
                dim || l.kind == 2 -> MaterialTheme.colorScheme.onSurfaceVariant
                l.kind == 1 -> C_CASH
                else -> MaterialTheme.colorScheme.onSurface
            }
            Row(Modifier.weight(1f).then(if (l.flagged) Modifier.background(flagColor.copy(alpha = 0.14f)).padding(vertical = 4.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                if (l.flagged) {
                    Box(Modifier.width(5.dp).height(28.dp).background(flagColor, RoundedCornerShape(3.dp)))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text((if (l.kind == 2) "\u2194 " else "") + l.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (dim) FontWeight.Normal else FontWeight.SemiBold, color = nameCol)
                    Text(l.date + l.subSuffix, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                if (l.chip.isNotEmpty()) Text(l.chip, style = MaterialTheme.typography.labelSmall, color = Color(l.chipColor), fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
                SumAmount(l.amountText, l.key, sum, l.amountNum, amtCol, bold = !dim)
            }
        }
    }
    if (onStep != null && !dim) ReorderBox(onStep, onDrop) { row() } else row()
}

@Composable
fun GroupHeader(open: Boolean, title: String, right: String, sub: Boolean = false, indent: Int = 0, accent: Color? = null, swipeArchive: (() -> Unit)? = null, onToggle: () -> Unit) {
    val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Text(if (open) "\u25BE " else "\u25B8 ", color = if (sub) MaterialTheme.colorScheme.onSurfaceVariant else (accent ?: MaterialTheme.colorScheme.primary))
        Text(title, style = MaterialTheme.typography.titleSmall, color = if (sub) MaterialTheme.colorScheme.onSurfaceVariant else (accent ?: MaterialTheme.colorScheme.primary))
        Spacer(Modifier.weight(1f))
        if (right.isNotEmpty()) Text(right, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Box(Modifier.padding(start = indent.dp, top = 4.dp, bottom = 4.dp)) {
        if (swipeArchive != null) SwipeActionBox(flagged = false, onArchive = swipeArchive, onTrash = null, onFlag = null, onClick = onToggle, arrangement = Arrangement.Start, header = true, content = content)
        else Row(Modifier.fillMaxWidth().clickable { onToggle() }, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Transactions grouped by calendar month; the first month starts open. Drag reorders inside a month only.
 *  While a row is held, a local order copy moves instantly and one rank is saved when the finger lifts. */
@Composable
fun MonthGrouped(lines: List<TxLine>, sortNewest: Boolean = true, onRank: ((TxLine, Double) -> Unit)? = null, accent: Color? = null, onGroupArchived: ((List<TxLine>) -> Unit)? = null, sum: SumState? = null, markColors: Map<String, Int> = emptyMap()) {
    if (lines.isEmpty()) return
    val sorted = lines.sortedWith(compareBy({ if (sortNewest) -it.eff() else it.eff() }))
    val byMonth = sorted.groupBy { it.date.take(7) }
    val keys = byMonth.keys.sorted().let { if (sortNewest) it.reversed() else it }
    val toggled = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val dragOrder = remember { androidx.compose.runtime.mutableStateMapOf<String, List<String>>() }
    val draggedKey = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val firstKey = keys.firstOrNull()
    fun orderBy(base: List<TxLine>, ord: List<String>): List<TxLine> =
        base.sortedBy { l -> ord.indexOf(l.key).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    keys.forEach { k ->
        val base = byMonth[k]!!
        val ls = dragOrder[k]?.let { orderBy(base, it) } ?: base
        val open = toggled[k] ?: (k == firstKey)
        val net = ls.sumOf { it.amountNum }
        GroupHeader(open, monthTitle(k) + if (open) "" else "  (${ls.size})", (if (net > 0) "+" else "") + amt(net), accent = accent,
            swipeArchive = if (onGroupArchived != null && ls.isNotEmpty()) ({ val g = ls; ls.forEach { it.onArchive?.invoke() }; onGroupArchived.invoke(g) }) else null) { toggled[k] = !open }
        if (open) ls.forEach { l ->
            key(l.key) {
            TxRow(l, flagColor = Color(markColors[l.key] ?: MARK_RED), onStep = if (onRank != null) ({ d ->
                val cur = dragOrder[k]?.let { orderBy(base, it) } ?: base
                val i = cur.indexOfFirst { it.key == l.key }
                val j = i + d
                if (i >= 0 && j in cur.indices) {
                    val o = cur.map { it.key }.toMutableList()
                    o.add(j, o.removeAt(i))
                    dragOrder[k] = o
                    draggedKey[k] = l.key
                }
            }) else null, onDrop = {
                val o = dragOrder.remove(k)
                val dk = draggedKey.remove(k)
                if (o != null && dk != null && onRank != null) {
                    val byKey = base.associateBy { it.key }
                    val others = o.filter { it != dk }.mapNotNull { byKey[it] }
                    val to = o.indexOf(dk)
                    val line = byKey[dk]
                    if (line != null && to >= 0) {
                        val r = rankBetween(others.getOrNull(to - 1)?.eff(), others.getOrNull(to)?.eff(), sortNewest)
                        if (r != line.eff()) onRank(line, r)
                    }
                }
            }, sum = sum)
            }
        }
    }
}

/** The one archive header, used by all four archives: title on the left, a Back button alone on the right. */
@Composable
fun ArchiveHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onBack) { Text("Back") }
    }
}

/**
 * One bar of the archive tree: a year at full width, a month inset to the axis its cards sit on.
 * [trailing] is an optional figure drawn at the right end, used by the History page for the month
 * total; every other caller leaves it empty and looks exactly as before.
 */
@Composable
fun ArchiveBar(open: Boolean, title: String, count: Int, startInset: androidx.compose.ui.unit.Dp, endInset: androidx.compose.ui.unit.Dp, trailing: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = startInset, end = endInset)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (open) "\u25BE " else "\u25B8 ", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text("($count)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!trailing.isNullOrEmpty()) {
            Spacer(Modifier.weight(1f))
            Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One archived row as a card, on the same axis as its month bar. Swipe left to unarchive or trash it. */
@Composable
private fun ArchiveCardRow(l: TxLine, startInset: androidx.compose.ui.unit.Dp, endInset: androidx.compose.ui.unit.Dp) {
    SwipeActionBox(flagged = false, dim = true, onArchive = l.onArchive, onTrash = l.onTrash, onFlag = null, onClick = l.onClick) {
        Row(
            Modifier.fillMaxWidth().padding(start = startInset, end = endInset)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text((if (l.kind == 2) "\u2194 " else "") + l.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(l.date + l.subSuffix, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (l.chip.isNotEmpty()) Text(l.chip, style = MaterialTheme.typography.labelSmall, color = Color(l.chipColor), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
            Text(l.amountText, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Full-screen archive of one page. Years are full-width bars, months are bars inset to their own axis,
 * and the cards sit exactly on the month bar's axis. The newest year starts open, every month closed.
 */
@Composable
fun ArchivePage(title: String, lines: List<TxLine>, onBack: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val search = q.trim().lowercase()
    val shown = if (search.isEmpty()) lines else lines.filter {
        it.name.lowercase().contains(search) || it.chip.lowercase().contains(search) ||
            it.date.contains(search) || it.amountText.lowercase().contains(search) || money(it.amountNum).contains(search)
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ArchiveHeader(title, onBack)
        OutlinedTextField(
            value = q, onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search " + title.lowercase()) },
            trailingIcon = { if (q.isNotEmpty()) TextButton(onClick = { q = "" }) { Text("Clear") } }
        )
        if (lines.isEmpty()) {
            Text("Nothing archived yet. Swipe left on a transaction and tap Archive.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (shown.isEmpty()) {
            Text("Nothing here matches.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val sorted = shown.sortedByDescending { it.eff() }
            val years = sorted.groupBy { it.date.take(4) }
            val yKeys = years.keys.sortedDescending()
            val yTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
            val mTog = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
            val monthInset = 10.dp
            val monthEndInset = 8.dp
            yKeys.forEach { y ->
                val yl = years[y]!!
                val yOpen = yTog[y] ?: (y == yKeys.first())
                ArchiveBar(yOpen, y, yl.size, 0.dp, 0.dp) { yTog[y] = !yOpen }
                if (yOpen) {
                    val months = yl.groupBy { it.date.take(7) }
                    months.keys.sortedDescending().forEach { m ->
                        val ml = months[m]!!
                        val mOpen = mTog[m] ?: false
                        ArchiveBar(mOpen, monthTitle(m), ml.size, monthInset, monthEndInset) { mTog[m] = !mOpen }
                        if (mOpen) ml.forEach { l -> ArchiveCardRow(l, monthInset, monthEndInset) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Swipeable credit card visuals. Tap opens the full edit screen; Mark paid sits on the card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CreditCarousel(list: List<CardSummary>, selected: Int, today: java.time.LocalDate, onSelect: (Int) -> Unit, onEdit: (CardSummary) -> Unit, onPay: (CardSummary) -> Unit, onMove: (Int, Int) -> Unit = { _, _ -> }) {
    if (list.isEmpty()) return
    val pager = rememberPagerState(initialPage = selected.coerceIn(0, list.size - 1), pageCount = { list.size })
    LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
    val scope = rememberCoroutineScope()
    var reordering by remember { mutableStateOf(false) }
    var dragX by remember { mutableStateOf(0f) }
    var order by remember { mutableStateOf<List<Int>?>(null) }
    var dragId by remember { mutableStateOf<Int?>(null) }
    var startIdx by remember { mutableStateOf(0) }
    val ids = list.map { it.card.id }
    LaunchedEffect(ids) { if (dragId == null) order = null }
    LaunchedEffect(order, dragId) { if (dragId == null && order != null) { kotlinx.coroutines.delay(1500); order = null } }
    val shown = order?.let { o -> o.mapNotNull { id -> list.firstOrNull { it.card.id == id } }.takeIf { it.size == list.size } } ?: list
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.longPressReorder(
            onActive = { on ->
                reordering = on
                if (on) { startIdx = pager.currentPage.coerceIn(0, shown.size - 1); dragId = shown[startIdx].card.id; order = shown.map { it.card.id } }
                else {
                    val id = dragId; val o = order; dragId = null
                    val delta = if (id != null && o != null) o.indexOf(id) - startIdx else 0
                    if (id != null && delta != 0) onMove(id, delta) else order = null
                }
            },
            onDrag = { dragX = it },
            onMove = { dir ->
                val o = order; val id = dragId
                if (o != null && id != null) {
                    val i = o.indexOf(id); val j = i + dir
                    if (i >= 0 && j in o.indices) { order = o.toMutableList().apply { add(j, removeAt(i)) }; scope.launch { pager.scrollToPage(j) } }
                }
            })) {
        Box(Modifier.offset { IntOffset(dragX.toInt(), 0) }.graphicsLayer { val sc = if (reordering) 1.04f else 1f; scaleX = sc; scaleY = sc }) {
        HorizontalPager(pager, pageSpacing = 12.dp) { i ->
            val s = shown[i]
            val limit = s.card.creditLimit
            val days = s.dueDate?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
            val dueText = when {
                s.dueDate == null -> "Nothing due"
                s.overdue -> "Overdue by ${-days!!} days: ${amt(s.dueAmount)}"
                days == 0L -> "Due today: ${amt(s.dueAmount)}"
                else -> "Next due ${amt(s.dueAmount)} by ${s.dueDate}"
            }
            WalletCardVisual(
                title = s.card.name, last4 = s.card.last4, badge = if (s.owedOverridden) "edited" else null,
                leftLabel = "OWED", leftValue = amt(s.remaining), rightLabel = "AVAILABLE", rightValue = amt(s.available),
                ratio = if (limit > 0) (s.remaining / limit).toFloat() else 0f, footer = "Limit ${amt(limit)}",
                footer2 = dueText, footer2Color = if (s.overdue) Color(0xFFFF8A80) else Color(0xFFE8E8EE),
                action = if (s.dueItems.isNotEmpty()) ("Mark paid" to { onPay(s) }) else null,
                statementAmount = s.card.statementAmount?.let { amt(it) },
                statementMinimum = s.card.statementMinimum?.let { amt(it) },
                statementPoints = s.card.rewardPoints?.let { pointsLabel(it) },
                statementLine = statementLineOf(s.card),
                creditText = if (s.card.prepaid > 0) "Paid ahead: " + amt(s.card.prepaid) else "",
                statementDueShort = s.card.statementDue?.let {
                    runCatching { java.time.LocalDate.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) }.getOrNull()
                } ?: "",
                c1 = s.card.color?.let { Color(it) } ?: Color(CREDIT_GRADS[i % CREDIT_GRADS.size]),
                modifier = Modifier.clickable { onEdit(s) }
            )
        }
        }
        }
        PagerDots(list.size, pager.currentPage)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DebitPage(
    cards: List<DebitCard>, deposits: List<DebitDeposit>, expenses: List<Expense>, transfers: List<Transfer>,
    creditCards: List<Card>, selected: Int, onSelect: (Int) -> Unit,
    onTransfer: (DebitCard) -> Unit, onEditTransfer: (Transfer) -> Unit,
    onEdit: (DebitCard) -> Unit, onOpenExpense: (Expense) -> Unit,
    onAddExpense: (DebitCard) -> Unit,
    onAddDeposit: (DebitCard) -> Unit = {}, onEditDeposit: (DebitDeposit) -> Unit = {},
    sortNewest: Boolean = true, onToggleSort: () -> Unit = {},
    onLineAction: (Char, Int, String) -> Unit = { _, _, _ -> }, onRank: (TxLine, Double) -> Unit = { _, _ -> }, sum: SumState? = null,
    headerModeOf: (Int) -> Int = { 0 }, headerCustomOf: (Int) -> Int = { 0 }, onHeaderColor: (DebitCard) -> Unit = {}, onMove: (Int, Int) -> Unit = { _, _ -> }, onGroupArchived: (List<TxLine>) -> Unit = {},
    markColors: Map<String, Int> = emptyMap()
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val pager = rememberPagerState(initialPage = selected.coerceIn(0, (cards.size - 1).coerceAtLeast(0)), pageCount = { cards.size })
        LaunchedEffect(pager.currentPage) { onSelect(pager.currentPage) }
        val scope = rememberCoroutineScope()
        var reordering by remember { mutableStateOf(false) }
        var dragX by remember { mutableStateOf(0f) }
        var order by remember { mutableStateOf<List<Int>?>(null) }
        var dragId by remember { mutableStateOf<Int?>(null) }
        var startIdx by remember { mutableStateOf(0) }
        val ids = cards.map { it.id }
        LaunchedEffect(ids) { if (dragId == null) order = null }
        LaunchedEffect(order, dragId) { if (dragId == null && order != null) { kotlinx.coroutines.delay(1500); order = null } }
        val shown = order?.let { o -> o.mapNotNull { id -> cards.firstOrNull { it.id == id } }.takeIf { it.size == cards.size } } ?: cards
        if (cards.isEmpty()) {
            Text("No debit cards yet. Add your debit cards with their balance. Set the SMS sender and last 4 digits so bank messages go to the right card.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Box(Modifier.longPressReorder(
                onActive = { on ->
                    reordering = on
                    if (on) { startIdx = pager.currentPage.coerceIn(0, shown.size - 1); dragId = shown[startIdx].id; order = shown.map { it.id } }
                    else {
                        val id = dragId; val o = order; dragId = null
                        val delta = if (id != null && o != null) o.indexOf(id) - startIdx else 0
                        if (id != null && delta != 0) onMove(id, delta) else order = null
                    }
                },
                onDrag = { dragX = it },
                onMove = { dir ->
                    val o = order; val id = dragId
                    if (o != null && id != null) {
                        val i = o.indexOf(id); val j = i + dir
                        if (i >= 0 && j in o.indices) { order = o.toMutableList().apply { add(j, removeAt(i)) }; scope.launch { pager.scrollToPage(j) } }
                    }
                })) {
            Box(Modifier.offset { IntOffset(dragX.toInt(), 0) }.graphicsLayer { val sc = if (reordering) 1.04f else 1f; scaleX = sc; scaleY = sc }) {
            HorizontalPager(pager, pageSpacing = 12.dp) { i ->
                val c = shown[i]
                WalletCardVisual(
                    title = c.name, last4 = c.last4, badge = null,
                    leftLabel = "BALANCE", leftValue = amt(debitBalance(c, deposits, expenses, transfers)), rightLabel = "", rightValue = "",
                    ratio = null, footer = if (c.smsSender.isNullOrBlank()) "No SMS sender set" else "SMS: ${c.smsSender}", c1 = Color(c.color),
                    modifier = Modifier.clickable { onEdit(c) }
                )
            }
            }
            }
            PagerDots(cards.size, pager.currentPage)
            val c = cards[pager.currentPage.coerceIn(0, cards.size - 1)]
            androidx.compose.runtime.LaunchedEffect(c.id) { sum?.clear() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAddExpense(c) }, shape = RoundedCornerShape(20.dp)) { Text("+ Expense") }
                OutlinedButton(onClick = { onAddDeposit(c) }, shape = RoundedCornerShape(20.dp)) { Text("+ Deposit") }
                OutlinedButton(onClick = { onTransfer(c) }, shape = RoundedCornerShape(20.dp)) { Text("Transfer") }
            }
            M3Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Transactions", fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onToggleSort) { Text(if (sortNewest) "Newest first \u2193" else "Oldest first \u2191", style = MaterialTheme.typography.labelMedium) }
                            HeaderColorMenu { onHeaderColor(c) }
                        }
                    }
                    Text("Tap the name to open, the amount to sum.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val all = mutableListOf<TxLine>()
                    expenses.filter { it.debitCardId == c.id && !it.archived }.forEach { e ->
                        all.add(TxLine(e.date, e.merchant.ifBlank { "No merchant" }, "-" + amt(e.amount), -e.amount, 0, false,
                            subSuffix = if (e.photo != null) " \u2022 \uD83D\uDCF7" else "", key = "E" + e.id, rank = e.rank, tie = e.id * 1e-7, flagged = e.flagged,
                            onArchive = { onLineAction('E', e.id, "archive") }, onTrash = { onLineAction('E', e.id, "trash") }, onFlag = { onLineAction('E', e.id, "flag") }) { onOpenExpense(e) })
                    }
                    deposits.filter { it.cardId == c.id && !it.archived }.forEach { d ->
                        all.add(TxLine(d.date, d.label.ifBlank { "Deposit" }, "+" + amt(d.amount), d.amount, 1, false,
                            key = "D" + d.id, rank = d.rank, tie = d.id * 1e-7,
                            onArchive = { onLineAction('D', d.id, "archive") }, onTrash = { onLineAction('D', d.id, "trash") }) { onEditDeposit(d) })
                    }
                    transfers.filter { (it.fromRef == "D:" + c.id || it.toRef == "D:" + c.id) && !it.archived }.forEach { t ->
                        val out = t.fromRef == "D:" + c.id
                        all.add(TxLine(t.date, (if (out) "To " else "From ") + refLabel(if (out) t.toRef else t.fromRef, creditCards, cards),
                            (if (out) "-" else "+") + amt(t.amount), if (out) -t.amount else t.amount, 2, false,
                            key = "T" + t.id, rank = t.rank, tie = t.id * 1e-7,
                            onArchive = { onLineAction('T', t.id, "archive") }, onTrash = { onLineAction('T', t.id, "trash") }) { onEditTransfer(t) })
                    }
                    var debitQuery by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = debitQuery, onValueChange = { debitQuery = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Search this card's transactions") }
                    )
                    val dq = debitQuery.trim().lowercase()
                    val shownLines = if (dq.isBlank()) all else all.filter {
                        it.name.lowercase().contains(dq) || it.amountText.replace(",", "").contains(dq) || money(it.amountNum).contains(dq)
                    }
                    if (all.isEmpty()) Text("Nothing yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else if (shownLines.isEmpty()) Text("Nothing matches this search", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MonthGrouped(shownLines, sortNewest, onRank, accent = when (headerModeOf(c.id)) { 1 -> null; 2 -> Color(headerCustomOf(c.id)); else -> Color(c.color) }, onGroupArchived = onGroupArchived, sum = sum, markColors = markColors)
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
fun DebitCardDialog(initial: DebitCard?, currentBalance: Double? = null, onSaveBalance: ((Double) -> Unit)? = null, onDismiss: () -> Unit, onSave: (DebitCard) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var sender by remember { mutableStateOf(initial?.smsSender ?: "") }
    var balance by remember { mutableStateOf(if (initial == null) "" else currentBalance?.let { num(it) } ?: "") }
    var color by remember { mutableStateOf(initial?.color ?: DEBIT_COLORS[0]) }
    var colourOpen by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(initial?.autoImport ?: true) }
    var dep by remember { mutableStateOf(initial?.depositsAdd ?: true) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add debit card" else "Edit debit card") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Card name", name) { name = it }
                Field("Last 4 digits", last4, KeyboardType.Number) { last4 = it.filter { ch -> ch.isDigit() }.take(4) }
                Field("SMS sender (as in your messages)", sender) { sender = it }
                if (initial == null || onSaveBalance != null) Field("Current balance (EGP)", balance, KeyboardType.Decimal) { balance = it }
                Text("Color", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ColourDot(color) { colourOpen = true }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Import this card's SMS automatically", Modifier.weight(1f)); Switch(auto, { auto = it })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Deposits and salary add to the balance", Modifier.weight(1f)); Switch(dep, { dep = it })
                }
                Text("Messages from the sender that mention these 4 digits go to this card. Purchases subtract, deposits add.", style = MaterialTheme.typography.bodySmall)
                if (error) Text("Enter a name${if (initial == null) " and a balance" else ""}", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete card", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val b = balance.replace(",", "").toDoubleOrNull()
                val needBalance = initial == null || onSaveBalance != null
                if (name.isBlank() || (needBalance && b == null)) error = true
                else {
                    onSave(DebitCard(id = initial?.id ?: 0, name = name.trim(), last4 = last4.ifBlank { null }, smsSender = sender.trim().ifBlank { null },
                        startBalance = initial?.startBalance ?: b!!, color = color, autoImport = auto, depositsAdd = dep, sortOrder = initial?.sortOrder ?: 0))
                    if (initial != null && b != null && b != currentBalance) onSaveBalance?.invoke(b)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (colourOpen) PaletteDialog(color, onDismiss = { colourOpen = false }) { color = it; colourOpen = false }
}

@Composable
fun ImportReportDialog(st: ImportStats, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import result") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Scanned ${st.scanned} messages", style = MaterialTheme.typography.bodySmall)
                listOf("Credit added" to st.creditAdded, "Debit added" to st.debitAdded, "Deposits added" to st.depositAdded,
                    "Duplicates skipped" to st.duplicate, "Unusually large" to Analytics.unusualCount(st.addedAmounts), "Skipped" to (st.unparsed + st.ignored)).forEach { (n, v) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(n); Text("$v", fontWeight = FontWeight.Bold)
                    }
                }
                if (st.otherSenders > 0) Text("${st.otherSenders} messages from other senders were not read.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (st.warnings.isNotEmpty()) {
                    Text("Worth checking", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Text("These messages had no card digits, so they were saved on the credit card. If one was really a debit purchase, delete it here and import it from the debit card's Import SMS.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    st.warnings.take(20).forEach { wmsg ->
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(12.dp)).padding(10.dp)) {
                            Text(wmsg.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(wmsg.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
                if (st.skipped.isNotEmpty()) {
                    Text("Skipped messages", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    st.skipped.take(40).forEach { s ->
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(10.dp)) {
                            Text(s.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(s.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun DepositDialog(card: DebitCard, initial: DebitDeposit?, onDismiss: () -> Unit, onSave: (DebitDeposit) -> Unit, onDelete: (() -> Unit)?, onArchive: (() -> Unit)? = null,
                  cashBalance: Double = 0.0, onSaveTransfer: ((Transfer) -> Unit)? = null) {
    var amount by remember { mutableStateOf(initial?.amount?.let { num(it) } ?: "") }
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var date by remember { mutableStateOf(initial?.date ?: java.time.LocalDate.now().toString()) }
    var error by remember { mutableStateOf(false) }
    var fromCash by remember { mutableStateOf(initial == null && onSaveTransfer != null) }
    val amt = amount.replace(",", "").toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add deposit to ${card.name}" else "Edit deposit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (initial == null && onSaveTransfer != null) {
                    Text("From", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(fromCash, { fromCash = true }, { Text("Cash") })
                        FilterChip(!fromCash, { fromCash = false }, { Text("Outside") })
                    }
                }
                Field("Amount", amount, KeyboardType.Decimal) { amount = it }
                if (fromCash && amt != null && amt > 0 && amt > cashBalance)
                    Text("Cash on hand is EGP " + amtShort(cashBalance) + ". This leaves cash at " + amtShort(cashBalance - amt) + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Field("Note (salary, transfer...)", label) { label = it }
                DateField("Date", date, false) { date = it }
                if (error) Text("Please check the amount", color = MaterialTheme.colorScheme.error)
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete deposit", color = MaterialTheme.colorScheme.error) }
                if (onArchive != null) TextButton(onClick = onArchive) { Text(if (initial?.archived == true) "Unarchive" else "Archive", color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.replace(",", "").toDoubleOrNull()
                if (a == null || a <= 0) error = true
                else if (fromCash && onSaveTransfer != null) onSaveTransfer(Transfer(fromRef = "CASH", toRef = "D:" + card.id, amount = a, date = date, note = label.trim()))
                else onSave(DebitDeposit(id = initial?.id ?: 0, cardId = card.id, amount = a, date = date, label = label.trim(), smsKey = initial?.smsKey))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** A slider whose track shows the colors it picks: rainbow for hue, white-to-color for saturation, black-to-color for brightness. */

@Composable
fun HeaderPill(text: String, filled: Boolean, onClick: () -> Unit) {
    val bg = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.padding(start = 6.dp).background(bg, RoundedCornerShape(16.dp)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
}


/** The "..." next to the sort button in a Transactions card; holds "Group header color". */
@Composable
fun OverflowMenu(items: List<Pair<String, () -> Unit>>, fontSize: androidx.compose.ui.unit.TextUnit = 16.sp) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("...", fontWeight = FontWeight.Bold, fontSize = fontSize) }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { (label, action) ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
        }
    }
}

/** The Transactions header's dots: one entry, the group header colour. */
@Composable
fun HeaderColorMenu(onHeaderColor: () -> Unit) = OverflowMenu(listOf("Group header color" to onHeaderColor))


/** Long-press the card for a moment, then drag left/right: the card follows the finger (onDrag gets the pixel offset)
 *  and onMove(-1 or +1) fires each time the finger passes about a fifth of the card width. */
fun Modifier.longPressReorder(onActive: (Boolean) -> Unit, onMove: (Int) -> Unit, onDrag: (Float) -> Unit = {}): Modifier = composed {
    val curActive by rememberUpdatedState(onActive)
    val curMove by rememberUpdatedState(onMove)
    val curDrag by rememberUpdatedState(onDrag)
    this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val res = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                    if (c.changedToUp() || (c.position - down.position).getDistance() > slop) return@withTimeoutOrNull false
                }
                @Suppress("UNREACHABLE_CODE") true
            }
            if (res != null) return@awaitEachGesture
            curActive(true)
            var acc = 0f
            var lastX = down.position.x
            val step = size.width * 0.18f
            try {
                while (true) {
                    val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    val x = c.position.x
                    val dx = x - lastX
                    lastX = x
                    c.consume()
                    if (c.changedToUp() || !c.pressed) break
                    acc += dx
                    if (kotlin.math.abs(acc) > step) {
                        curMove(if (acc > 0) 1 else -1)
                        acc = 0f
                    }
                    curDrag(acc)
                }
            } finally { curDrag(0f); curActive(false) }
        }
    }
}
