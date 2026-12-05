package com.example.cardtracker

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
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

data class SmsRule(val phrase: String, val kind: RuleKind)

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
                SmsRule(o.getString("phrase"), k)
            }
        } catch (_: Exception) { emptyList() }
    }

    fun save(c: Context, list: List<SmsRule>) {
        val a = org.json.JSONArray()
        list.forEach { a.put(org.json.JSONObject().put("phrase", it.phrase).put("kind", it.kind.name)) }
        p(c).edit().putString("smsRules", a.toString()).apply()
    }

    /** The first taught rule whose phrase appears in the message, or null. */
    fun match(c: Context, body: String): RuleKind? {
        val rules = load(c)
        if (rules.isEmpty()) return null
        val b = norm(body)
        return rules.firstOrNull { it.phrase.isNotBlank() && b.contains(norm(it.phrase)) }?.kind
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

/** The App Rules page: two rows, each opens its own page. */
@Composable
fun AppRulesPage(onOpenLearner: () -> Unit, onOpenMerchants: () -> Unit) {
    val ctx = LocalContext.current
    val nRules = SmsRules.load(ctx).size
    val nMerch = Prefs.rules(ctx).size
    RulesNavRow("Message Learner", "Teach the app what bank messages mean ($nRules taught)", onOpenLearner)
    RulesNavRow("Learned Merchants ($nMerch)", "Merchant = category the app remembered", onOpenMerchants)
}

/** Message Learner page: teach a message; taught messages are grouped under their meaning, each group collapsed. */
@Composable
fun MessageLearnerPage(toast: (String) -> Unit) {
    val ctx = LocalContext.current
    var rules by remember { mutableStateOf(SmsRules.load(ctx)) }
    var teaching by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SmsRule?>(null) }
    var lastDeleted by remember { mutableStateOf<SmsRule?>(null) }
    var open by remember { mutableStateOf(setOf<RuleKind>()) }
    Text("Explain a bank message to the app, for example \"this means ATM withdrawal\". It is used the next time messages are imported or arrive. Old entries are not changed. Tap a taught message to edit it.", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = { teaching = true }) { Text("Teach a message") }
    lastDeleted?.let { d ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Deleted: \"${d.phrase.take(40)}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { rules = rules + d; SmsRules.save(ctx, rules); lastDeleted = null; toast("Restored") }) { Text("Undo") }
        }
    }
    RuleKind.values().forEach { k ->
        val mine = rules.filter { it.kind == k }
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
                    Text("\"${r.phrase.take(80)}\"", Modifier.weight(1f).clickable { editing = r }, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { editing = r }) { Text("Edit") }
                    TextButton(onClick = { rules = rules - r; SmsRules.save(ctx, rules); lastDeleted = r }) { Text("Delete") }
                }
            }
        }
        HorizontalDivider()
    }
    if (teaching) TeachDialog(onDismiss = { teaching = false }, onSave = { r ->
        rules = rules + r; SmsRules.save(ctx, rules); open = open + r.kind; teaching = false; toast("Rule saved")
    })
    editing?.let { old ->
        TeachDialog(
            initialPhrase = old.phrase, initialKind = old.kind,
            onDismiss = { editing = null },
            onSave = { r ->
                rules = if (old in rules) rules.map { if (it == old) r else it } else rules + r
                SmsRules.save(ctx, rules); open = open + r.kind; editing = null; toast("Rule updated")
            }
        )
    }
}

/** Learned Merchants page: merchant = category pairs the app remembered. Tap a row to edit it. */
@Composable
fun LearnedMerchantsPage() {
    val ctx = LocalContext.current
    var merchants by remember { mutableStateOf(Prefs.rules(ctx)) }
    var editKey by remember { mutableStateOf<String?>(null) }
    var lastDeleted by remember { mutableStateOf<Pair<String, String>?>(null) }
    var merging by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    Text("When you change an item's category, the app remembers merchant = category and uses it for new items. Tap a merchant to edit it.", style = MaterialTheme.typography.bodySmall)
    Text("${merchants.size} learned", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { merging = !merging; picked.clear() }) { Text(if (merging) "Done merging" else "Merge merchants") }
        if (merging) Button(enabled = picked.size >= 2, onClick = {
            val target = picked.first()
            val rest = picked.drop(1)
            var m = merchants
            rest.forEach { m = m - it }
            merchants = m; Prefs.setRules(ctx, m); picked.clear(); merging = false
        }) { Text("Merge ${picked.size} into first picked") }
    }
    if (merging) Text("Tick two or more names that are the same shop. They become the first ticked name (its category wins). This changes the learned rules; past items keep their category.", style = MaterialTheme.typography.bodySmall)
    lastDeleted?.let { d ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Deleted: ${d.first}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { merchants = merchants + d; Prefs.setRules(ctx, merchants); lastDeleted = null }) { Text("Undo") }
        }
    }
    if (merchants.isEmpty()) Text("No rules yet", style = MaterialTheme.typography.bodySmall)
    merchants.entries.sortedBy { it.key }.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (merging) Checkbox(checked = k in picked, onCheckedChange = { on -> if (on) picked.add(k) else picked.remove(k) })
            Text("$k  ->  $v", Modifier.weight(1f).clickable { if (!merging) editKey = k })
            if (!merging) {
                TextButton(onClick = { editKey = k }) { Text("Edit") }
                TextButton(onClick = { merchants = merchants - k; Prefs.setRules(ctx, merchants); lastDeleted = k to v }) { Text("Delete") }
            }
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
                    Row(Modifier.fillMaxWidth()) {
                        Prefs.categories(ctx).take(4).forEach { c -> TextButton(onClick = { cat = c }) { Text(c) } }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val nk = Prefs.ruleKey(name)
                    if (nk.isNotBlank() && cat.isNotBlank()) {
                        merchants = (merchants - key) + (nk to cat.trim())
                        Prefs.setRules(ctx, merchants)
                    }
                    editKey = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editKey = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TeachDialog(onDismiss: () -> Unit, onSave: (SmsRule) -> Unit, initialPhrase: String = "", initialKind: RuleKind = RuleKind.ATM) {
    val ctx = LocalContext.current
    var phrase by remember { mutableStateOf(initialPhrase) }
    var kind by remember { mutableStateOf(initialKind) }
    var picking by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf<List<SmsMsg>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPhrase.isBlank()) "Teach a message" else "Edit taught message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("1. Paste the message, or pick it from your SMS. Then keep only the words that identify it (for example \"ATM\" or \"cash withdrawal\"). Every message containing these words gets the meaning below.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(phrase, { phrase = it }, label = { Text("Words to look for") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                TextButton(onClick = {
                    try { inbox = SmsImporter.recentMessages(ctx); picking = true; err = null }
                    catch (e: SecurityException) { err = "SMS permission is missing" }
                }) { Text("Pick from my SMS") }
                Text("2. What does it mean?", style = MaterialTheme.typography.bodySmall)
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
                if (phrase.trim().length < 3) err = "Write at least 3 characters" else onSave(SmsRule(phrase.trim(), kind))
            }) { Text("Save rule") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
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
