package com.example.cardtracker

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** What a message means, as taught by the user in Settings > App Rules. */
enum class RuleKind(val label: String) {
    ATM("ATM withdrawal (debit card money goes to cash)"),
    EXPENSE("Purchase / expense"),
    DEPOSIT("Deposit / money in (debit card)"),
    REFUND("Refund (not imported)"),
    IGNORE("Ignore (OTP, promo, other)"),
    FEE("Fee / bank charge (expense)"),
    TRANSFER("Transfer between my cards (not an expense)"),
    CASH_DEPOSIT("Cash deposit (cash goes into the debit card)"),
    CARD_PAYMENT("Credit card payment (from debit, not an expense)"),
    REVERSAL("Reversal / cancelled transaction (skipped)")
}

/** What a taught meaning does to a message. Kept free of the database so it can be unit tested. */
sealed class RulePlan {
    object Skip : RulePlan()
    data class Fee(val amount: Double, val merchant: String) : RulePlan()
    data class Move(val amount: Double, val fromRef: String, val toRef: String, val note: String) : RulePlan()
}

object RulePlans {
    const val FEE_NAME = "Bank fee"
    /** Meanings that always belong to a debit card. */
    val DEBIT_ONLY = setOf(RuleKind.ATM, RuleKind.DEPOSIT, RuleKind.TRANSFER, RuleKind.CASH_DEPOSIT, RuleKind.CARD_PAYMENT)

    /** Money coming IN (otherwise it is money going OUT). */
    fun isMoneyIn(body: String): Boolean {
        val l = body.lowercase()
        return SmsParser.parseDeposit(body) != null ||
            listOf("credited", "received", "added to", "\u0627\u0633\u062a\u0644\u0645\u062a", "\u062a\u0645 \u0625\u0636\u0627\u0641\u0629", "\u062a\u0645 \u0627\u0636\u0627\u0641\u0629").any { l.contains(it) }
    }

    /** Null means: use the normal path (Purchase, ATM, Deposit, or no rule). cardRef is "D:<id>". */
    fun planFor(rule: RuleKind?, body: String, cardRef: String): RulePlan? {
        if (rule == null) return null
        if (rule == RuleKind.IGNORE || rule == RuleKind.REFUND || rule == RuleKind.REVERSAL) return RulePlan.Skip
        val amt = SmsParser.amountOf(body) ?: return null
        return when (rule) {
            RuleKind.FEE -> RulePlan.Fee(amt, FEE_NAME)
            RuleKind.CASH_DEPOSIT -> RulePlan.Move(amt, "CASH", cardRef, "Cash deposit")
            RuleKind.CARD_PAYMENT -> RulePlan.Move(amt, cardRef, "EXT", "Credit card payment")
            RuleKind.TRANSFER -> if (isMoneyIn(body)) RulePlan.Move(amt, "EXT", cardRef, "Transfer in") else RulePlan.Move(amt, cardRef, "EXT", "Transfer out")
            else -> null
        }
    }
}

data class SmsRule(val phrase: String, val kind: RuleKind, val source: String? = null)

/** The filter chip that means "rules taught for any message". */
const val ANY_SOURCE = "any"

/**
 * Which taught meaning a message gets. A rule taught for this source (an app or an SMS sender)
 * is checked first, then the ones taught for any message. Pure, so it can be unit tested.
 */
fun matchRule(rules: List<SmsRule>, body: String, source: String?): RuleKind? {
    fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()
    val b = norm(body)
    fun hit(r: SmsRule) = r.phrase.isNotBlank() && b.contains(norm(r.phrase))
    if (source != null) rules.firstOrNull { it.source == source && hit(it) }?.let { return it.kind }
    return rules.firstOrNull { it.source == null && hit(it) }?.kind
}

object SmsRules {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    fun load(c: Context): List<SmsRule> {
        val j = p(c).getString("smsRules", null) ?: return emptyList()
        return try {
            val a = org.json.JSONArray(j)
            (0 until a.length()).mapNotNull {
                val o = a.getJSONObject(it)
                val k = runCatching { RuleKind.valueOf(o.getString("kind")) }.getOrNull() ?: return@mapNotNull null
                SmsRule(o.getString("phrase"), k, o.optString("source", "").ifBlank { null })
            }
        } catch (_: Exception) { emptyList() }
    }

    fun save(c: Context, list: List<SmsRule>) {
        val a = org.json.JSONArray()
        list.forEach { r ->
            val o = org.json.JSONObject().put("phrase", r.phrase).put("kind", r.kind.name)
            if (r.source != null) o.put("source", r.source)
            a.put(o)
        }
        p(c).edit().putString("smsRules", a.toString()).apply()
    }

    /** The first rule for this source, then the first one taught for any message, or null. */
    fun match(c: Context, body: String, source: String? = null): RuleKind? {
        val rules = load(c)
        if (rules.isEmpty()) return null
        return matchRule(rules, body, source)
    }
}

/** The "App Rules" row in Settings; it opens its own page. */
@Composable
fun AppRulesRow(onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("App Rules", style = MaterialTheme.typography.titleMedium)
            Text("Everything the app learned from you: taught messages and learned merchants.", style = MaterialTheme.typography.bodySmall)
        }
        Text("\u203A", style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider()
}

/** One tappable row on the App Rules page. */
@Composable
private fun RulesNavRow(title: String, sub: String, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen() }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Text("\u203A", style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider()
}

/** The App Rules page: each row opens its own page. */
@Composable
fun AppRulesPage(onOpenLearner: () -> Unit, onOpenCategoriesRules: () -> Unit, onOpenMerchantsRules: () -> Unit) {
    val ctx = LocalContext.current
    val nRules = SmsRules.load(ctx).size
    val nMerch = Prefs.rules(ctx).size
    RulesNavRow("Message Learner", "Teach the app what bank messages mean ($nRules taught)", onOpenLearner)
    RulesNavRow("Categories Rules ($nMerch)", "Which category each merchant belongs to", onOpenCategoriesRules)
    RulesNavRow("Merchants Rules ($nMerch)", "Merge the names that are the same shop", onOpenMerchantsRules)
}

/** Message Learner: teach a message for one app, one sender, or for any message. */
@Composable
fun MessageLearnerPage(toast: (String) -> Unit, initialSource: String? = null, autoTeach: Boolean = false) {
    val ctx = LocalContext.current
    var rules by remember { mutableStateOf(SmsRules.load(ctx)) }
    var teaching by remember { mutableStateOf(autoTeach) }
    var editing by remember { mutableStateOf<SmsRule?>(null) }
    var lastDeleted by remember { mutableStateOf<SmsRule?>(null) }
    var open by remember { mutableStateOf(setOf<RuleKind>()) }
    var filter by remember { mutableStateOf<String?>(initialSource) }
    val sources = rules.mapNotNull { it.source }.distinct()
    val shown = rules.filter { r ->
        filter == null || (filter == ANY_SOURCE && r.source == null) || r.source == filter
    }

    Text(
        "Explain a bank message to the app, for example \"this means ATM withdrawal\". A rule can apply to any message, or only to one app's notifications or one SMS sender. It is used the next time messages are imported or arrive. Old entries are not changed. Tap a taught message to edit it.",
        style = MaterialTheme.typography.bodySmall
    )
    OutlinedButton(onClick = { teaching = true }) { Text("Teach a message") }
    lastDeleted?.let { d ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Deleted: \"${d.phrase.take(40)}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { rules = rules + d; SmsRules.save(ctx, rules); lastDeleted = null; toast("Restored") }) { Text("Undo") }
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
        FilterChip(selected = filter == ANY_SOURCE, onClick = { filter = ANY_SOURCE }, label = { Text("Any message") })
        sources.forEach { src ->
            FilterChip(selected = filter == src, onClick = { filter = src }, label = { Text(sourceLabel(ctx, src)) })
        }
    }
    RuleKind.values().forEach { k ->
        val mine = shown.filter { it.kind == k }
        if (filter == null || mine.isNotEmpty()) {
            val isOpen = k in open
            Row(Modifier.fillMaxWidth().clickable { open = if (isOpen) open - k else open + k }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isOpen) "\u25BE " else "\u25B8 ", color = MaterialTheme.colorScheme.primary)
                Text(k.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text("${mine.size}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isOpen) {
                if (mine.isEmpty()) Text("No messages yet", style = MaterialTheme.typography.bodySmall)
                mine.forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editing = r }) {
                            Text("\"${r.phrase.take(80)}\"", style = MaterialTheme.typography.bodyMedium)
                            Text(sourceLabel(ctx, r.source), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { editing = r }) { Text("Edit") }
                        TextButton(onClick = { rules = rules - r; SmsRules.save(ctx, rules); lastDeleted = r }) { Text("Delete") }
                    }
                }
            }
            HorizontalDivider()
        }
    }
    if (teaching) TeachDialog(onDismiss = { teaching = false }, onSave = { r ->
        rules = rules + r; SmsRules.save(ctx, rules); open = open + r.kind; teaching = false; toast("Rule saved")
    }, initialSource = initialSource)
    editing?.let { old ->
        TeachDialog(
            initialPhrase = old.phrase, initialKind = old.kind, initialSource = old.source,
            onDismiss = { editing = null },
            onSave = { r ->
                rules = if (old in rules) rules.map { if (it == old) r else it } else rules + r
                SmsRules.save(ctx, rules); open = open + r.kind; editing = null; toast("Rule updated")
            }
        )
    }
}

/** A recorded merge: names folded into [target] when the merge was made. */
data class MergeMember(val name: String, val oldCategory: String)
data class MergeRecord(val target: String, val date: String, val members: List<MergeMember>)

fun parseMerges(s: String): List<MergeRecord> = try {
    val a = org.json.JSONArray(s)
    (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val ms = o.optJSONArray("members") ?: org.json.JSONArray()
        MergeRecord(o.optString("target"), o.optString("date"),
            (0 until ms.length()).map { j -> val m = ms.getJSONObject(j); MergeMember(m.optString("name"), m.optString("oldCategory")) })
    }
} catch (_: Exception) { emptyList() }

private fun mergesJson(list: List<MergeRecord>): String {
    val a = org.json.JSONArray()
    list.forEach { r ->
        a.put(org.json.JSONObject().apply {
            put("target", r.target); put("date", r.date)
            put("members", org.json.JSONArray().also { arr -> r.members.forEach { m -> arr.put(org.json.JSONObject().apply { put("name", m.name); put("oldCategory", m.oldCategory) }) } })
        })
    }
    return a.toString()
}

private fun mergeDate(d: String): String = runCatching {
    java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH))
}.getOrDefault(d)

private val MERGE_AMBER = Color(0xFFA96B00)

/** Categories Rules: merchant = category pairs, grouped under their category. Merging lives on the Merchants Rules page. */
@Composable
fun LearnedMerchantsPage() {
    val ctx = LocalContext.current
    var merchants by remember { mutableStateOf(Prefs.rules(ctx)) }
    var editKey by remember { mutableStateOf<String?>(null) }
    var lastDeleted by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Every section starts closed on each visit to the page; tapping a header opens it. Nothing is remembered.
    var opened by remember { mutableStateOf(setOf<String>()) }

    fun saveRules(m: Map<String, String>) { merchants = m; Prefs.setRules(ctx, m) }

    Text("When you change an item's category, the app remembers merchant = category and uses it for new items. Tap a merchant to edit it.", style = MaterialTheme.typography.bodySmall)
    Text("${merchants.size} learned", style = MaterialTheme.typography.titleSmall)
    lastDeleted?.let { d ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Deleted: ${d.first}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { saveRules(merchants + d); lastDeleted = null }) { Text("Undo") }
        }
    }

    // ----- one section per category -----
    if (merchants.isEmpty()) Text("No rules yet", style = MaterialTheme.typography.bodySmall)
    merchants.entries.groupBy { it.value }.toSortedMap().forEach { (cat, rows) ->
        val open = cat in opened
        Row(
            Modifier.fillMaxWidth().clickable { opened = if (open) opened - cat else opened + cat }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(if (open) "\u25BE" else "\u25B8", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(cat, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Box(Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(9.dp)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text("${rows.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (open) rows.sortedBy { it.key }.forEach { (k, v) ->
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).clickable { editKey = k }) {
                    Text(k, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(v, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { editKey = k }) { Text("Edit") }
                TextButton(onClick = { saveRules(merchants - k); lastDeleted = k to v }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }

    editKey?.let { key ->
        var name by remember(key) { mutableStateOf(key) }
        var cat by remember(key) { mutableStateOf(merchants[key] ?: "") }
        AlertDialog(
            onDismissRequest = { editKey = null },
            title = { Text("Edit learned merchant") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Merchant") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(cat, { cat = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    // The quick picks scroll sideways instead of wrapping onto a second line.
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Prefs.categories(ctx).forEach { c -> SelectablePill(c, cat == c) { cat = c } }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val nk = Prefs.ruleKey(name)
                    if (nk.isNotBlank() && cat.isNotBlank()) {
                        saveRules((merchants - key) + (nk to cat.trim()))
                    }
                    editKey = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editKey = null }) { Text("Cancel") } }
        )
    }
}

/** Merchants Rules: every learned merchant in one flat list, merged in pairs, with the merge history under it. */
@Composable
fun MerchantsRulesPage() {
    val ctx = LocalContext.current
    var merchants by remember { mutableStateOf(Prefs.rules(ctx)) }
    var merges by remember { mutableStateOf(parseMerges(Prefs.ruleMerges(ctx))) }
    var merging by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val picked = remember { mutableStateListOf<String>() }
    // The merged name starts as the first ticked name and stops following it once he types his own.
    var mergeName by remember { mutableStateOf("") }
    var mergeNameTyped by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(picked.toList()) {
        if (!mergeNameTyped) mergeName = picked.firstOrNull() ?: ""
    }

    fun saveRules(m: Map<String, String>) { merchants = m; Prefs.setRules(ctx, m) }
    fun saveMerges(l: List<MergeRecord>) { merges = l; Prefs.setRuleMerges(ctx, mergesJson(l)) }

    Text("Every merchant the app learned, in one list. Tick two or more names that are the same shop and merge them, so their spending adds up under one name. Every merge is saved below with its own Undo.", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { merging = !merging; picked.clear() }) { Text(if (merging) "Done merging" else "Merge merchants") }
        if (merging) Button(enabled = picked.size >= 2, onClick = {
            val first = picked.first()
            val rest = picked.drop(1)
            val keptCat = merchants[first] ?: ""
            val newName = mergeName.trim().ifEmpty { first }
            val newKey = Prefs.ruleKey(newName).ifBlank { first }
            val removed = rest.mapNotNull { n -> merchants[n]?.let { MergeMember(n, it) } }
            val after = merchants - rest.toSet()
            saveRules(if (newKey == first) after else (after - first) + (newKey to keptCat))
            if (removed.isNotEmpty()) saveMerges(merges + MergeRecord(newKey, java.time.LocalDate.now().toString(), removed))
            note = "Merged ${removed.size} name${if (removed.size == 1) "" else "s"} into $newKey"
            picked.clear(); merging = false; mergeName = ""; mergeNameTyped = false
        }) { Text("Merge ${picked.size}") }
    }
    if (merging) OutlinedTextField(
        value = mergeName,
        onValueChange = { mergeName = it; mergeNameTyped = it.isNotBlank() },
        label = { Text("Merged name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    if (merging) Text("Tick two or more names that are the same shop. They become the merged name below (its category wins). This changes the learned rules; past items keep their category. The merge is saved under Merged below, so you can undo it.", style = MaterialTheme.typography.bodySmall)
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }

    if (merchants.isEmpty()) Text("No merchants learned yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    merchants.keys.sorted().forEach { k ->
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (merging) Checkbox(checked = k in picked, onCheckedChange = { on -> if (on) picked.add(k) else picked.remove(k) })
            Column(
                Modifier.weight(1f).clickable {
                    if (merging) { if (k in picked) picked.remove(k) else picked.add(k) }
                }
            ) {
                Text(k, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(merchants[k] ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    // ----- merged -----
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Merged", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text("undo is per merge", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (merges.isEmpty()) Text("No merges recorded yet. Merges made before this update were not recorded and cannot be undone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    merges.forEach { r ->
        val pending = r.members.filter { merchants[it.name] == null || merchants[it.name] == it.oldCategory }
        val kept = r.members.filter { merchants[it.name] != null && merchants[it.name] != it.oldCategory }
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pending.isNotEmpty()) {
                    Text(pending.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
                    Text(" \u2192 ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(r.target, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
            Text("merged ${mergeDate(r.date)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (kept.isNotEmpty()) Text(
                "kept: " + kept.joinToString(", ") { it.name + " (now " + (merchants[it.name] ?: "") + ")" },
                style = MaterialTheme.typography.bodySmall, color = MERGE_AMBER, fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pending.isNotEmpty()) OutlinedButton(onClick = {
                    val m = merchants.toMutableMap()
                    pending.forEach { m[it.name] = it.oldCategory }
                    saveRules(m)
                    val left = kept.toList()
                    saveMerges(if (left.isEmpty()) merges.filter { it != r } else merges.map { if (it == r) it.copy(members = left) else it })
                    note = "Undone: ${pending.size} name${if (pending.size == 1) "" else "s"} back" + (if (kept.isEmpty()) "" else ", ${kept.size} kept because it was re-taught")
                }) { Text("Undo") }
                if (kept.isNotEmpty()) OutlinedButton(onClick = {
                    val m = merchants.toMutableMap()
                    kept.forEach { m[it.name] = it.oldCategory }
                    saveRules(m)
                    saveMerges(if (pending.isEmpty()) merges.filter { it != r } else merges.map { if (it == r) it.copy(members = pending.toList()) else it })
                    note = "Replaced ${kept.size} name${if (kept.size == 1) "" else "s"} with the old categories"
                }) { Text("Replace anyway") }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun TeachDialog(
    onDismiss: () -> Unit,
    onSave: (SmsRule) -> Unit,
    initialPhrase: String = "",
    initialKind: RuleKind = RuleKind.ATM,
    initialSource: String? = null
) {
    val ctx = LocalContext.current
    var phrase by remember { mutableStateOf(initialPhrase) }
    var kind by remember { mutableStateOf(initialKind) }
    var source by remember { mutableStateOf(initialSource) }
    var picking by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf<List<SmsMsg>?>(null) }
    var samples by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSamples by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPhrase.isBlank()) "Teach a message" else "Edit taught message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("1. What is this rule for?", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = source == null, onClick = { source = null }, label = { Text("Any message") })
                    if (initialSource != null) {
                        FilterChip(selected = source == initialSource, onClick = { source = initialSource }, label = { Text(sourceLabel(ctx, initialSource)) })
                    }
                }
                Text("2. Paste the message, or pick one. Then keep only the words that identify it (for example \"ATM\" or \"cash withdrawal\"). Every message containing these words gets the meaning below.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(phrase, { phrase = it }, label = { Text("Words to look for") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                if (source == null) {
                    TextButton(onClick = {
                        try { inbox = SmsImporter.recentMessages(ctx); picking = true; err = null }
                        catch (e: SecurityException) { err = "SMS permission is missing" }
                    }) { Text("Pick from my SMS") }
                } else if (Sources.isApp(source)) {
                    TextButton(onClick = {
                        samples = Prefs.samples(ctx, Sources.key(source))
                        showSamples = true
                        if (samples.isEmpty()) err = "Nothing captured from this app yet"
                    }) { Text("Pick from this app's notifications") }
                } else {
                    TextButton(onClick = {
                        try { inbox = SmsImporter.messagesOf(ctx, Sources.key(source), 90); picking = true; err = null }
                        catch (e: SecurityException) { err = "SMS permission is missing" }
                    }) { Text("Pick from this sender's messages") }
                }
                Text("3. What does it mean?", style = MaterialTheme.typography.bodySmall)
                RuleKind.values().forEach { k ->
                    Row(Modifier.fillMaxWidth().clickable { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = kind == k, onClick = { kind = k })
                        Text(k.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (phrase.trim().length < 3) err = "Write at least 3 characters" else onSave(SmsRule(phrase.trim(), kind, source))
            }) { Text("Save rule") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (showSamples) {
        AlertDialog(
            onDismissRequest = { showSamples = false },
            title = { Text("Notifications from this app") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    if (samples.isEmpty()) Text("Nothing captured yet. A notification is kept here only after the app posts one.")
                    samples.forEach { t ->
                        Column(Modifier.fillMaxWidth().clickable { phrase = t; showSamples = false }.padding(vertical = 6.dp)) {
                            Text(t.replace("\n", " ").take(160), style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showSamples = false }) { Text("Back") } }
        )
    }
    if (picking) {
        var q by remember { mutableStateOf("") }
        val list = (inbox ?: emptyList()).filter { q.isBlank() || it.body.contains(q, true) || it.address.contains(q, true) }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Pick a message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(q, { q = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(list.take(150), key = { it.id }) { m ->
                            Column(Modifier.fillMaxWidth().clickable { phrase = m.body; picking = false }.padding(vertical = 6.dp)) {
                                Text(m.address, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(m.body.replace("\n", " ").take(140), style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Back") } }
        )
    }
}
