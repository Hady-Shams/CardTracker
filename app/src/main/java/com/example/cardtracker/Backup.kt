package com.example.cardtracker

import org.json.JSONArray
import org.json.JSONObject

object Backup {
    fun toJson(cards: List<Card>, purchases: List<Purchase>, expenses: List<Expense> = emptyList(), recurring: List<Recurring> = emptyList(), income: List<Income> = emptyList(), settings: JSONObject? = null): String {
        val root = JSONObject()
        root.put("app", "CardTracker")
        root.put("format", 1)
        val ca = JSONArray()
        cards.forEach { c ->
            ca.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("last4", c.last4 ?: JSONObject.NULL)
                put("smsSender", c.smsSender ?: JSONObject.NULL)
                put("cycleStartDay", c.cycleStartDay); put("lastPayDay", c.lastPayDay)
                put("creditLimit", c.creditLimit); put("dueOverride", c.dueOverride ?: JSONObject.NULL)
                put("sortOrder", c.sortOrder); put("owedOverride", c.owedOverride ?: JSONObject.NULL)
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
                put("refunded", p.refunded); put("flagged", p.flagged); put("manualOrder", p.manualOrder); put("category", p.category ?: JSONObject.NULL)
            })
        }
        val ea = JSONArray()
        expenses.forEach { e ->
            ea.put(JSONObject().apply {
                put("id", e.id); put("amount", e.amount); put("date", e.date); put("merchant", e.merchant)
                put("category", e.category); put("type", e.type); put("note", e.note); put("smsKey", e.smsKey ?: JSONObject.NULL); put("deletedAt", e.deletedAt ?: JSONObject.NULL); put("flagged", e.flagged)
            })
        }
        val ra = JSONArray()
        recurring.forEach { r -> ra.put(JSONObject().apply { put("id", r.id); put("name", r.name); put("amount", r.amount); put("yearly", r.yearly); put("nextDate", r.nextDate) }) }
        val ia = JSONArray()
        income.forEach { i -> ia.put(JSONObject().apply { put("id", i.id); put("label", i.label); put("amount", i.amount); put("date", i.date) }) }
        root.put("cards", ca); root.put("purchases", pa); root.put("expenses", ea); root.put("recurring", ra); root.put("income", ia)
        if (settings != null) root.put("settings", settings)
        return root.toString(2)
    }

    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

    data class Data(val cards: List<Card>, val purchases: List<Purchase>, val expenses: List<Expense>, val recurring: List<Recurring> = emptyList(), val income: List<Income> = emptyList(), val settings: JSONObject? = null)

    fun parse(text: String): Data {
        val root = JSONObject(text)
        require(root.optString("app") == "CardTracker") { "Not a Card Tracker backup" }
        val cards = (0 until root.getJSONArray("cards").length()).map { i ->
            val o = root.getJSONArray("cards").getJSONObject(i)
            Card(
                id = o.getInt("id"), name = o.getString("name"), last4 = o.str("last4"),
                smsSender = o.str("smsSender"), cycleStartDay = o.getInt("cycleStartDay"),
                lastPayDay = o.getInt("lastPayDay"), creditLimit = o.getDouble("creditLimit"),
                dueOverride = o.str("dueOverride"), sortOrder = o.optInt("sortOrder", 0),
                owedOverride = if (o.isNull("owedOverride") || !o.has("owedOverride")) null else o.getDouble("owedOverride")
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
                category = if (o.isNull("category")) null else o.optString("category")
            )
        }
        val ex = if (!root.has("expenses")) emptyList() else (0 until root.getJSONArray("expenses").length()).map { i ->
            val o = root.getJSONArray("expenses").getJSONObject(i)
            Expense(
                id = o.getInt("id"), amount = o.getDouble("amount"), date = o.getString("date"),
                merchant = o.optString("merchant", ""), category = o.optString("category", ""),
                type = o.optString("type", "CASH"), note = o.optString("note", ""), smsKey = o.str("smsKey"),
                deletedAt = if (o.isNull("deletedAt") || !o.has("deletedAt")) null else o.getLong("deletedAt"),
                flagged = o.optBoolean("flagged", false)
            )
        }
        val rec = if (!root.has("recurring")) emptyList() else root.getJSONArray("recurring").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Recurring(id = o.getInt("id"), name = o.getString("name"), amount = o.getDouble("amount"), yearly = o.optBoolean("yearly", false), nextDate = o.getString("nextDate")) } } }
        val inc = if (!root.has("income")) emptyList() else root.getJSONArray("income").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Income(id = o.getInt("id"), label = o.optString("label", ""), amount = o.getDouble("amount"), date = o.getString("date")) } } }
        return Data(cards, ps, ex, rec, inc, root.optJSONObject("settings"))
    }
}
