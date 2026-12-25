package com.example.cardtracker

import org.json.JSONArray
import org.json.JSONObject

object Backup {
    /** Bump only when the file shape changes in a way this build cannot read. */
    const val FORMAT = 1

    const val NOT_A_BACKUP = "This file is not an Expenses Tracker backup. Choose the .json file the app exported (Expenses-Tracker-backup-<date>.json)."

    /** The app version that wrote an export, for the marker new files carry. */
    fun appVersion(ctx: android.content.Context): Pair<String, Int> = runCatching {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pi.versionCode
        (pi.versionName ?: "") to code
    }.getOrDefault("" to 0)

    /** What a backup holds, shown before anything is replaced. */
    data class Summary(
        val cards: Int, val purchases: Int, val expenses: Int, val debitCards: Int,
        val deposits: Int, val transfers: Int, val investAccounts: Int,
        val version: String?, val format: Int
    ) {
        fun countsText(): String {
            fun n(k: Int, one: String, many: String) = "$k " + if (k == 1) one else many
            val parts = mutableListOf(n(cards, "card", "cards"), n(purchases, "purchase", "purchases"), n(expenses, "expense", "expenses"))
            if (debitCards > 0) parts += n(debitCards, "debit card", "debit cards")
            if (deposits > 0) parts += n(deposits, "deposit", "deposits")
            if (investAccounts > 0) parts += n(investAccounts, "investment account", "investment accounts")
            return "This file holds " + parts.joinToString(", ") + "."
        }
    }

    /** Result of reading a picked file: either something restorable, or a plain reason why not. */
    sealed class Inspect {
        data class Ok(val data: Data, val summary: Summary) : Inspect()
        data class Bad(val reason: String) : Inspect()
    }

    /**
     * Reads a picked file and decides whether it is a backup this build can restore, without
     * touching the database. Every refusal says why, so the dialog can explain it.
     */
    fun inspect(text: String): Inspect {
        if (!text.trimStart().startsWith("{")) return Inspect.Bad(NOT_A_BACKUP)
        val root = try { JSONObject(text) } catch (_: Exception) {
            return Inspect.Bad("This file is not readable as a backup. Nothing was changed.")
        }
        val app = if (root.has("app") && !root.isNull("app")) root.optString("app") else null
        if (app != null && app != "CardTracker") {
            return Inspect.Bad("This file was made by a different app, not Expenses Tracker. Nothing was changed.")
        }
        if (!root.has("cards")) {
            return Inspect.Bad("This file has no card list, so it is not an Expenses Tracker backup. Nothing was changed.")
        }
        val format = root.optInt("format", FORMAT)
        if (format > FORMAT) {
            return Inspect.Bad("This backup was made by a newer version of Expenses Tracker. Update the app, then restore it. Nothing was changed.")
        }
        val data = try { parse(text) } catch (e: Exception) {
            return Inspect.Bad("This backup is damaged and could not be read. Nothing was changed.")
        }
        val version = root.optString("version", "").ifBlank { null }
        return Inspect.Ok(data, Summary(data.cards.size, data.purchases.size, data.expenses.size,
            data.debitCards.size, data.deposits.size, data.transfers.size, data.investAccounts.size, version, format))
    }

    fun toJson(cards: List<Card>, purchases: List<Purchase>, expenses: List<Expense> = emptyList(), recurring: List<Recurring> = emptyList(), income: List<Income> = emptyList(), settings: JSONObject? = null, debitCards: List<DebitCard> = emptyList(), deposits: List<DebitDeposit> = emptyList(), transfers: List<Transfer> = emptyList(), photos: Map<String, String>? = null, deletedSmsKeys: List<String> = emptyList(), investAccounts: List<InvestAccount> = emptyList(), investEntries: List<InvestEntry> = emptyList(), version: String = "", versionCode: Int = 0): String {
        val root = JSONObject()
        root.put("app", "CardTracker")
        root.put("format", FORMAT)
        root.put("version", version)
        root.put("versionCode", versionCode)
        val ca = JSONArray()
        cards.forEach { c ->
            ca.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("last4", c.last4 ?: JSONObject.NULL)
                put("smsSender", c.smsSender ?: JSONObject.NULL)
                put("cycleStartDay", c.cycleStartDay); put("lastPayDay", c.lastPayDay)
                put("creditLimit", c.creditLimit); put("dueOverride", c.dueOverride ?: JSONObject.NULL)
                put("sortOrder", c.sortOrder); put("owedOverride", c.owedOverride ?: JSONObject.NULL); put("autoImport", c.autoImport); put("color", c.color ?: JSONObject.NULL); put("prepaid", c.prepaid)
                put("statementAmount", c.statementAmount ?: JSONObject.NULL); put("statementMinimum", c.statementMinimum ?: JSONObject.NULL)
                put("statementDue", c.statementDue ?: JSONObject.NULL); put("statementMonth", c.statementMonth ?: JSONObject.NULL)
                put("rewardPoints", c.rewardPoints ?: JSONObject.NULL)
            })
        }
        val pa = JSONArray()
        purchases.forEach { p ->
            pa.put(JSONObject().apply {
                put("id", p.id); put("cardId", p.cardId); put("amount", p.amount)
                put("purchaseDate", p.purchaseDate); put("settlementDate", p.settlementDate ?: JSONObject.NULL)
                put("description", p.description); put("months", p.months)
                put("paidInstallments", p.paidInstallments); put("delayReason", p.delayReason ?: JSONObject.NULL)
                put("smsKey", p.smsKey ?: JSONObject.NULL)
                put("installmentAmount", p.installmentAmount ?: JSONObject.NULL)
                put("deletedAt", p.deletedAt ?: JSONObject.NULL)
                put("refunded", p.refunded); put("flagged", p.flagged); put("manualOrder", p.manualOrder); put("category", p.category ?: JSONObject.NULL); put("isTransfer", p.isTransfer); put("photo", p.photo ?: JSONObject.NULL); put("archived", p.archived); put("rank", p.rank); put("smsBody", p.smsBody ?: JSONObject.NULL)
            })
        }
        val ea = JSONArray()
        expenses.forEach { e ->
            ea.put(JSONObject().apply {
                put("id", e.id); put("amount", e.amount); put("date", e.date); put("merchant", e.merchant)
                put("category", e.category); put("type", e.type); put("note", e.note); put("smsKey", e.smsKey ?: JSONObject.NULL); put("deletedAt", e.deletedAt ?: JSONObject.NULL); put("flagged", e.flagged); put("debitCardId", e.debitCardId ?: JSONObject.NULL); put("photo", e.photo ?: JSONObject.NULL); put("archived", e.archived); put("rank", e.rank); put("smsBody", e.smsBody ?: JSONObject.NULL)
            })
        }
        val ra = JSONArray()
        recurring.forEach { r -> ra.put(JSONObject().apply { put("id", r.id); put("name", r.name); put("amount", r.amount); put("yearly", r.yearly); put("nextDate", r.nextDate) }) }
        val ia = JSONArray()
        income.forEach { i -> ia.put(JSONObject().apply { put("id", i.id); put("label", i.label); put("amount", i.amount); put("date", i.date) }) }
        root.put("cards", ca); root.put("purchases", pa); root.put("expenses", ea); root.put("recurring", ra); root.put("income", ia)
        if (settings != null) root.put("settings", settings)
        root.put("debitCards", JSONArray().also { a -> debitCards.forEach { d -> a.put(JSONObject().apply {
            put("id", d.id); put("name", d.name); put("last4", d.last4 ?: JSONObject.NULL); put("smsSender", d.smsSender ?: JSONObject.NULL)
            put("startBalance", d.startBalance); put("color", d.color); put("autoImport", d.autoImport); put("depositsAdd", d.depositsAdd); put("sortOrder", d.sortOrder) }) } })
        root.put("deposits", JSONArray().also { a -> deposits.forEach { d -> a.put(JSONObject().apply {
            put("id", d.id); put("cardId", d.cardId); put("amount", d.amount); put("date", d.date); put("label", d.label); put("smsKey", d.smsKey ?: JSONObject.NULL); put("archived", d.archived); put("rank", d.rank); put("smsBody", d.smsBody ?: JSONObject.NULL) }) } })
        root.put("transfers", JSONArray().also { a -> transfers.forEach { t -> a.put(JSONObject().apply {
            put("id", t.id); put("fromRef", t.fromRef); put("toRef", t.toRef); put("amount", t.amount); put("fee", t.fee); put("date", t.date); put("note", t.note)
            put("smsKey", t.smsKey ?: JSONObject.NULL); put("purchaseId", t.purchaseId ?: JSONObject.NULL); put("feePurchaseId", t.feePurchaseId ?: JSONObject.NULL); put("archived", t.archived); put("rank", t.rank); put("smsBody", t.smsBody ?: JSONObject.NULL) }) } })
        if (photos != null) root.put("photos", JSONObject().also { o -> photos.forEach { (k, v) -> o.put(k, v) } })
        root.put("investAccounts", JSONArray().also { a -> investAccounts.forEach { x -> a.put(JSONObject().apply { put("id", x.id); put("name", x.name); put("startBalance", x.startBalance); put("color", x.color); put("sortOrder", x.sortOrder); put("archived", x.archived); put("deletedAt", x.deletedAt ?: JSONObject.NULL) }) } })
        root.put("investEntries", JSONArray().also { a -> investEntries.forEach { x -> a.put(JSONObject().apply { put("id", x.id); put("accountId", x.accountId); put("date", x.date); put("value", x.value); put("note", x.note); put("transfersAtEntry", x.transfersAtEntry) }) } })
        root.put("deletedSmsKeys", JSONArray().also { a -> deletedSmsKeys.forEach { a.put(it) } })
        return root.toString(2)
    }

    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

    data class Data(val cards: List<Card>, val purchases: List<Purchase>, val expenses: List<Expense>, val recurring: List<Recurring> = emptyList(), val income: List<Income> = emptyList(), val settings: JSONObject? = null, val debitCards: List<DebitCard> = emptyList(), val deposits: List<DebitDeposit> = emptyList(), val transfers: List<Transfer> = emptyList(), val photos: Map<String, String> = emptyMap(), val deletedSmsKeys: List<String> = emptyList(), val investAccounts: List<InvestAccount> = emptyList(), val investEntries: List<InvestEntry> = emptyList())

    fun parse(text: String): Data {
        val root = JSONObject(text)
        val app = root.optString("app", "")
        // New files carry the marker; files from before it are accepted by their structure.
        require(app == "CardTracker" || (app.isEmpty() && root.has("cards"))) { "Not an Expenses Tracker backup" }
        val cards = (0 until root.getJSONArray("cards").length()).map { i ->
            val o = root.getJSONArray("cards").getJSONObject(i)
            Card(
                id = o.getInt("id"), name = o.getString("name"), last4 = o.str("last4"),
                smsSender = o.str("smsSender"), cycleStartDay = o.getInt("cycleStartDay"),
                lastPayDay = o.getInt("lastPayDay"), creditLimit = o.getDouble("creditLimit"),
                dueOverride = o.str("dueOverride"), sortOrder = o.optInt("sortOrder", 0),
                owedOverride = if (o.isNull("owedOverride") || !o.has("owedOverride")) null else o.getDouble("owedOverride"),
                autoImport = o.optBoolean("autoImport", true),
                color = if (o.isNull("color")) null else o.optInt("color"),
                prepaid = o.optDouble("prepaid", 0.0),
                statementAmount = if (!o.has("statementAmount") || o.isNull("statementAmount")) null else o.getDouble("statementAmount"),
                statementMinimum = if (!o.has("statementMinimum") || o.isNull("statementMinimum")) null else o.getDouble("statementMinimum"),
                statementDue = o.str("statementDue"),
                statementMonth = o.str("statementMonth"),
                rewardPoints = if (!o.has("rewardPoints") || o.isNull("rewardPoints")) null else o.getInt("rewardPoints")
            )
        }
        val ps = (0 until root.getJSONArray("purchases").length()).map { i ->
            val o = root.getJSONArray("purchases").getJSONObject(i)
            Purchase(
                id = o.getInt("id"), cardId = o.getInt("cardId"), amount = o.getDouble("amount"),
                purchaseDate = o.getString("purchaseDate"), settlementDate = o.str("settlementDate"),
                description = o.optString("description", ""), months = o.optInt("months", 1),
                paidInstallments = o.optInt("paidInstallments", 0), delayReason = o.str("delayReason"),
                smsKey = o.str("smsKey"),
                installmentAmount = if (o.isNull("installmentAmount")) null else o.getDouble("installmentAmount"),
                deletedAt = if (o.isNull("deletedAt")) null else o.getLong("deletedAt"),
                refunded = o.optDouble("refunded", 0.0),
                flagged = o.optBoolean("flagged", false), manualOrder = o.optInt("manualOrder", 0),
                category = if (o.isNull("category")) null else o.optString("category"),
                isTransfer = o.optBoolean("isTransfer", false), photo = o.str("photo"), archived = o.optBoolean("archived", false),
                rank = o.optDouble("rank", 0.0), smsBody = o.str("smsBody")
            )
        }
        val ex = if (!root.has("expenses")) emptyList() else (0 until root.getJSONArray("expenses").length()).map { i ->
            val o = root.getJSONArray("expenses").getJSONObject(i)
            Expense(
                id = o.getInt("id"), amount = o.getDouble("amount"), date = o.getString("date"),
                merchant = o.optString("merchant", ""), category = o.optString("category", ""),
                type = o.optString("type", "CASH"), note = o.optString("note", ""), smsKey = o.str("smsKey"),
                deletedAt = if (o.isNull("deletedAt") || !o.has("deletedAt")) null else o.getLong("deletedAt"),
                flagged = o.optBoolean("flagged", false),
                debitCardId = if (!o.has("debitCardId") || o.isNull("debitCardId")) null else o.getInt("debitCardId"),
                photo = o.str("photo"), archived = o.optBoolean("archived", false),
                rank = o.optDouble("rank", 0.0), smsBody = o.str("smsBody")
            )
        }
        val rec = if (!root.has("recurring")) emptyList() else root.getJSONArray("recurring").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Recurring(id = o.getInt("id"), name = o.getString("name"), amount = o.getDouble("amount"), yearly = o.optBoolean("yearly", false), nextDate = o.getString("nextDate")) } } }
        val inc = if (!root.has("income")) emptyList() else root.getJSONArray("income").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Income(id = o.getInt("id"), label = o.optString("label", ""), amount = o.getDouble("amount"), date = o.getString("date")) } } }
        val dc = if (!root.has("debitCards")) emptyList() else root.getJSONArray("debitCards").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            DebitCard(id = o.getInt("id"), name = o.getString("name"), last4 = o.str("last4"), smsSender = o.str("smsSender"), startBalance = o.optDouble("startBalance", 0.0),
                color = o.optInt("color", 0xFF2F7BFF.toInt()), autoImport = o.optBoolean("autoImport", true), depositsAdd = o.optBoolean("depositsAdd", true), sortOrder = o.optInt("sortOrder", 0)) } } }
        val dd = if (!root.has("deposits")) emptyList() else root.getJSONArray("deposits").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            DebitDeposit(id = o.getInt("id"), cardId = o.getInt("cardId"), amount = o.getDouble("amount"), date = o.getString("date"), label = o.optString("label", ""), smsKey = o.str("smsKey"), archived = o.optBoolean("archived", false), rank = o.optDouble("rank", 0.0), smsBody = o.str("smsBody")) } } }
        val tr = if (!root.has("transfers")) emptyList() else root.getJSONArray("transfers").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Transfer(id = o.getInt("id"), fromRef = o.getString("fromRef"), toRef = o.getString("toRef"), amount = o.getDouble("amount"), fee = o.optDouble("fee", 0.0), date = o.getString("date"), note = o.optString("note", ""),
                smsKey = o.str("smsKey"), purchaseId = if (o.isNull("purchaseId")) null else o.getInt("purchaseId"), feePurchaseId = if (o.isNull("feePurchaseId")) null else o.getInt("feePurchaseId"), archived = o.optBoolean("archived", false), rank = o.optDouble("rank", 0.0), smsBody = o.str("smsBody")) } } }
        val ph = root.optJSONObject("photos")?.let { o -> o.keys().asSequence().associateWith { o.getString(it) } } ?: emptyMap()
        val dk = root.optJSONArray("deletedSmsKeys")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val ia = root.optJSONArray("investAccounts")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            InvestAccount(id = o.getInt("id"), name = o.getString("name"), startBalance = o.optDouble("startBalance", 0.0), color = o.optInt("color", 0xFF5B6CFF.toInt()), sortOrder = o.optInt("sortOrder", 0), archived = o.optBoolean("archived", false),
                deletedAt = if (!o.has("deletedAt") || o.isNull("deletedAt")) null else o.getLong("deletedAt")) } } } ?: emptyList()
        // A file written before values carried their own transfer snapshot has no such field:
        // those entries get the snapshot today's rule implies, so the numbers do not move.
        val ieRaw = root.optJSONArray("investEntries")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            InvestEntry(id = o.getInt("id"), accountId = o.getInt("accountId"), date = o.getString("date"), value = o.getDouble("value"), note = o.optString("note", ""),
                transfersAtEntry = o.optDouble("transfersAtEntry", 0.0)) to o.has("transfersAtEntry") } } } ?: emptyList()
        val ie = ieRaw.map { (e, had) -> if (had) e else e.copy(transfersAtEntry = Invest.netThrough(e.accountId, tr, e.date)) }
        return Data(cards, ps, ex, rec, inc, root.optJSONObject("settings"), dc, dd, tr, ph, dk, ia, ie)
    }
}
