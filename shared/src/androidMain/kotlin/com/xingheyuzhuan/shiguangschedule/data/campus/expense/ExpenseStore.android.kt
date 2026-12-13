package com.xingheyuzhuan.shiguangschedule.data.campus.expense

import android.content.Context
import com.xingheyuzhuan.shiguangschedule.data.campus.pickup.AppContextHolder
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 手记账本存储：只增不改，本地保存。 */
internal object ExpenseStore {

    private const val PREFS = "brave_expense"
    private const val KEY = "items"
    private const val MAX = 2000

    @Serializable
    private data class Row(
        val id: String,
        val amount: Double,
        val category: String,
        val note: String,
        val at: Long,
        val source: String,
    )

    private fun prefs() = AppContextHolder.require().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(): List<Expense> {
        val raw = prefs().getString(KEY, null) ?: return emptyList()
        return runCatching {
            Json.decodeFromString<List<Row>>(raw)
                .map { Expense(it.id, it.amount, it.category, it.note, it.at, it.source) }
                .sortedByDescending { it.atMillis }
        }.getOrDefault(emptyList())
    }

    fun add(amount: Double, category: String, note: String, source: String): Expense {
        val item = Expense(
            id = UUID.randomUUID().toString(),
            amount = amount,
            category = category,
            note = note,
            atMillis = System.currentTimeMillis(),
            source = source,
        )
        val merged = (all() + item).take(MAX)
        val rows = merged.map { Row(it.id, it.amount, it.category, it.note, it.atMillis, it.source) }
        prefs().edit().putString(KEY, Json.encodeToString(rows)).apply()
        return item
    }

    fun remove(id: String) {
        val rows = all().filterNot { it.id == id }
            .map { Row(it.id, it.amount, it.category, it.note, it.atMillis, it.source) }
        prefs().edit().putString(KEY, Json.encodeToString(rows)).apply()
    }
}
