package com.xingheyuzhuan.shiguangschedule.data.campus.pickup

/** 桌面/非安卓平台只在内存里保留，重启即清空。 */
internal actual object PickupCodeBoard {

    private val entries = mutableListOf<PickupCode>()

    actual fun recent(limit: Int): List<PickupCode> =
        entries.sortedByDescending { it.at }.take(limit.coerceAtLeast(1))

    actual fun push(entry: PickupCode) {
        if (entry.code.isBlank()) return
        entries.removeAll { it.code == entry.code }
        entries.add(0, entry)
        while (entries.size > 10) entries.removeAt(entries.lastIndex)
    }

    actual fun remove(code: String) { entries.removeAll { it.code == code.trim() } }

    actual fun clear() = entries.clear()
}
