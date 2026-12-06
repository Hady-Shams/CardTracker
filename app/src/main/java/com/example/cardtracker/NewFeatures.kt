package com.example.cardtracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.YearMonth

/** Shared UI state for the "hide amounts" privacy mode (Prefs-persisted, see Prefs.hideAmounts). */
object UiState {
    var hideAmounts by mutableStateOf(false)
}

/** Vector eye: open when amounts are shown, with a diagonal slash when hidden. */
@Composable
fun EyeIcon(hidden: Boolean, tint: Color, sizeDp: Int = 22) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width; val h = size.height
        val st = Stroke(width = w * 2.2f / 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(0.06f * w, 0.5f * h)
            cubicTo(0.25f * w, 0.2f * h, 0.75f * w, 0.2f * h, 0.94f * w, 0.5f * h)
            cubicTo(0.75f * w, 0.8f * h, 0.25f * w, 0.8f * h, 0.06f * w, 0.5f * h)
        }
        drawPath(p, tint, style = st)
        drawCircle(tint, radius = 0.125f * w, center = Offset(0.5f * w, 0.5f * h), style = st)
        if (hidden) drawLine(tint, Offset(0.16f * w, 0.14f * h), Offset(0.84f * w, 0.86f * h), strokeWidth = st.width, cap = StrokeCap.Round)
    }
}

/** The shared hide/show amounts button (one setting for the whole app and the widget). */
@Composable
fun EyeButton(tint: Color = MaterialTheme.colorScheme.onSurface) {
    val ctx = LocalContext.current
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable {
            UiState.hideAmounts = !UiState.hideAmounts
            Prefs.setHideAmounts(ctx, UiState.hideAmounts)
            DueWidget.refresh(ctx)
        },
        contentAlignment = Alignment.Center
    ) { EyeIcon(UiState.hideAmounts, tint) }
}

/** Amount formatting that respects hide-amounts mode. Use in the main totals / list rows. */
fun amt(v: Double): String = if (UiState.hideAmounts) "\u2022\u2022\u2022" else money(v)
fun amtShort(v: Double): String = if (UiState.hideAmounts) "\u2022\u2022\u2022" else money(v).substringBefore('.')

/** Pure helpers added in 10.0. Kept free of Android/DB so they are unit-testable. */
object Analytics {
    const val UNUSUAL_FLOOR = 1000.0

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }

    /** Unusual = more than 3x the median of its month and above an absolute floor. */
    fun isUnusual(amount: Double, monthAmounts: List<Double>): Boolean {
        if (amount <= UNUSUAL_FLOOR) return false
        val m = median(monthAmounts.filter { it > 0 })
        return m <= 0 || amount > 3 * m
    }

    fun unusualCount(amounts: List<Double>): Int = amounts.count { isUnusual(it, amounts) }

    /** Total spending (purchases net of refunds + expenses) per month, oldest first, ending at [end]. */
    fun monthlyTotals(purchases: List<Purchase>, expenses: List<Expense>, months: Int, end: YearMonth): List<Pair<YearMonth, Double>> =
        (months - 1 downTo 0).map { back ->
            val ym = end.minusMonths(back.toLong())
            val p = purchases.filter { ymOf(it.purchaseDate) == ym }.sumOf { it.amount - it.refunded }
            val e = expenses.filter { ymOf(it.date) == ym }.sumOf { it.amount }
            ym to (p + e)
        }

    data class Suggestion(val name: String, val amount: Double, val months: Int, val lastDate: String) {
        val key: String get() = name.trim().lowercase()
    }

    /**
     * Detects likely recurring items: same name (case-insensitive) with a similar amount
     * (within 10% of the average) appearing in at least 3 different months.
     * [items] are (name, amount, yyyy-MM-dd) triples. Names in [excludeKeys] (lowercase) are skipped.
     */
    fun detectRecurring(items: List<Triple<String, Double, String>>, excludeKeys: Set<String> = emptySet()): List<Suggestion> {
        val out = mutableListOf<Suggestion>()
        items.filter { it.first.isNotBlank() && it.second > 0 }
            .groupBy { it.first.trim().lowercase() }
            .forEach { (key, rows) ->
                if (key in excludeKeys) return@forEach
                val months = rows.mapNotNull { ymOf(it.third) }.distinct()
                if (months.size < 3) return@forEach
                val avg = rows.sumOf { it.second } / rows.size
                val similar = rows.count { kotlin.math.abs(it.second - avg) <= avg * 0.10 + 0.01 }
                if (similar < 3) return@forEach
                val last = rows.maxByOrNull { it.third }!!
                out.add(Suggestion(rows.first().first.trim(), avg, months.size, last.third))
            }
        return out.sortedByDescending { it.amount }
    }

    /** Converts a foreign-currency amount to EGP. Returns (egpAmount, note suffix or null when already EGP). */
    fun toEgp(amount: Double, currency: String, rate: Double): Pair<Double, String?> {
        val code = currency.trim().uppercase()
        if (code.isEmpty() || code == "EGP" || rate <= 0) return amount to null
        val egp = amount * rate
        val suffix = "(${trimNum(amount)} $code @ ${trimNum(rate)})"
        return egp to suffix
    }

    private fun trimNum(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    private fun csvCell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** CSV sheet of all purchases + expenses: date,type,merchant,category,amount,card. */
    fun buildCsv(purchases: List<Purchase>, expenses: List<Expense>, cardNames: Map<Int, String>, debitNames: Map<Int, String>): String {
        val sb = StringBuilder("date,type,merchant,category,amount,card\n")
        val rows = mutableListOf<List<String>>()
        purchases.filter { it.deletedAt == null }.forEach { p ->
            rows.add(listOf(p.purchaseDate, "CREDIT", p.description, p.category ?: "", fmtCsv(p.amount - p.refunded), cardNames[p.cardId] ?: ""))
        }
        expenses.filter { it.deletedAt == null }.forEach { e ->
            rows.add(listOf(e.date, e.type, e.merchant, e.category, fmtCsv(e.amount), if (e.type == "DEBIT") (e.debitCardId?.let { debitNames[it] } ?: "Debit") else "Cash"))
        }
        rows.sortedBy { it[0] }.forEach { r -> sb.append(r.joinToString(",") { csvCell(it) }).append('\n') }
        return sb.toString()
    }

    /** Investments CSV: date,account,kind,amount,from_or_to,note. Kinds: START, VALUE, DEPOSIT, WITHDRAWAL. */
    fun buildInvestCsv(accounts: List<InvestAccount>, entries: List<InvestEntry>, transfers: List<Transfer>, cards: List<Card>, debits: List<DebitCard>): String {
        val sb = StringBuilder("date,account,kind,amount,from_or_to,note\n")
        val rows = mutableListOf<List<String>>()
        accounts.forEach { a ->
            val ref = "I:" + a.id
            if (a.startBalance != 0.0) rows.add(listOf("", a.name, "START", fmtCsv(a.startBalance), "", if (a.archived) "archived" else ""))
            entries.filter { it.accountId == a.id }.forEach { e -> rows.add(listOf(e.date, a.name, "VALUE", fmtCsv(e.value), "", e.note)) }
            transfers.filter { it.fromRef == ref || it.toRef == ref }.forEach { t ->
                val inn = t.toRef == ref
                rows.add(listOf(t.date, a.name, if (inn) "DEPOSIT" else "WITHDRAWAL", fmtCsv(t.amount), refLabel(if (inn) t.fromRef else t.toRef, cards, debits), t.note))
            }
        }
        rows.sortedWith(compareBy({ it[1] }, { it[0] })).forEach { r -> sb.append(r.joinToString(",") { csvCell(it) }).append('\n') }
        return sb.toString()
    }

    private fun fmtCsv(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    /**
     * Guesses (amount, merchant) from receipt OCR text: merchant = first non-blank line that is not
     * mostly a date/number; amount = the largest money-like number on a TOTAL line if present,
     * else the largest money-like number in the text.
     */
    fun parseReceipt(text: String): Pair<Double?, String?> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val numRe = Regex("""\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+\.\d{2}|\d+""")
        fun nums(s: String): List<Double> = numRe.findAll(s).mapNotNull { it.value.replace(",", "").toDoubleOrNull() }.filter { it > 0 }.toList()
        val totalLine = lines.lastOrNull { it.contains("total", true) && nums(it).isNotEmpty() }
        val amount = totalLine?.let { nums(it).maxOrNull() }
            ?: lines.flatMap { nums(it) }.maxOrNull()
        val merchant = lines.firstOrNull { l ->
            val letters = l.count { it.isLetter() }
            letters >= 3 && nums(l).sum() < 100000 && !l.contains("total", true)
        }?.take(40)
        return amount to merchant
    }

    fun nextMonthDate(from: String): String =
        runCatching { LocalDate.parse(from).plusMonths(1).toString() }.getOrDefault(LocalDate.now().plusMonths(1).toString())
}
