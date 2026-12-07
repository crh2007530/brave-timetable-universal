package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

import android.content.Context
import android.content.SharedPreferences

/**
 * SharedPreferences 版取件码看板。
 *
 * 存储格式：`code|platform|station|at`，多条用换行分隔，最多保留 10 条；
 * 超过 7 天的自动过期，避免旧码一直堆在卡片上。
 */
internal actual object PickupCodeBoard {

    private const val PREF_NAME = "pickup_codes"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_KEEP = 10
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val SEP = "\u0001"

    private fun prefs(): SharedPreferences =
        AppContextHolder.require().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun decode(raw: String?): List<PickupCode> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split(SEP)
            if (parts.size < 2) return@mapNotNull null
            val code = parts[0].trim()
            if (code.isEmpty()) return@mapNotNull null
            PickupCode(
                code = code,
                platform = parts.getOrNull(1).orEmpty(),
                station = parts.getOrNull(2).orEmpty(),
                at = parts.getOrNull(3)?.toLongOrNull() ?: 0L,
            )
        }
    }

    private fun encode(entries: List<PickupCode>): String = entries.joinToString("\n") {
        listOf(it.code, it.platform, it.station, it.at.toString()).joinToString(SEP)
    }

    private fun fresh(entries: List<PickupCode>): List<PickupCode> {
        val now = System.currentTimeMillis()
        return entries.filter { it.at <= 0L || now - it.at <= MAX_AGE_MS }
    }

    actual fun recent(limit: Int): List<PickupCode> {
        val all = decode(prefs().getString(KEY_ENTRIES, null))
        val alive = fresh(all)
        if (alive.size != all.size) {
            // 顺手把过期的从存储里清掉
            prefs().edit().putString(KEY_ENTRIES, encode(alive)).apply()
        }
        return alive.sortedByDescending { it.at }.take(limit.coerceAtLeast(1))
    }

    actual fun push(entry: PickupCode) {
        val normalized = entry.copy(
            code = entry.code.trim(),
            at = if (entry.at > 0L) entry.at else System.currentTimeMillis(),
        )
        if (normalized.code.isEmpty()) return
        val existing = fresh(decode(prefs().getString(KEY_ENTRIES, null)))
            .filterNot { it.code == normalized.code }
        val merged = (listOf(normalized) + existing).take(MAX_KEEP)
        prefs().edit().putString(KEY_ENTRIES, encode(merged)).apply()
    }

    actual fun remove(code: String) {
        val target = code.trim()
        if (target.isEmpty()) return
        val existing = decode(prefs().getString(KEY_ENTRIES, null))
            .filterNot { it.code == target }
        prefs().edit().putString(KEY_ENTRIES, encode(existing)).apply()
    }

    actual fun clear() {
        prefs().edit().remove(KEY_ENTRIES).apply()
    }
}
