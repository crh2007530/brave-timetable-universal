package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** 一条成绩记录。 */
@Serializable
data class GradeRecord(
    val id: String,
    val course: String,
    val credit: Double,
    val score: Double,
    val term: String = "",
)

/**
 * 成绩本地存储。
 *
 * 教务导入还没接通（需要统一身份认证的会话），所以先提供手动录入与示例数据，
 * 页面、统计、排序都是真的。
 */
@Single
class GradeRepository(@Named("AppSettings") private val store: DataStore<Preferences>) {
    private val gradesKey = stringPreferencesKey("brave_grade_records")

    val grades = store.data
        .map { read(it) }
        .distinctUntilChanged()

    suspend fun save(grade: GradeRecord) {
        store.edit { preferences ->
            val list = read(preferences).filterNot { it.id == grade.id } + grade
            preferences[gradesKey] = Json.encodeToString(list)
        }
    }

    /** 合并同步结果：同 id 覆盖，新 id 追加；返回真正变化的条数。 */
    suspend fun merge(incoming: List<GradeRecord>): Int {
        if (incoming.isEmpty()) return 0
        var changed = 0
        store.edit { preferences ->
            val existing = read(preferences).associateBy { it.id }
            val merged = existing.toMutableMap()
            incoming.forEach { item ->
                val old = merged[item.id]
                if (old == null || old.score != item.score || old.credit != item.credit) changed++
                merged[item.id] = item
            }
            preferences[gradesKey] = Json.encodeToString(merged.values.toList())
        }
        return changed
    }

    suspend fun delete(id: String) {
        store.edit { preferences ->
            preferences[gradesKey] = Json.encodeToString(read(preferences).filterNot { it.id == id })
        }
    }

    suspend fun clear() {
        store.edit { it[gradesKey] = Json.encodeToString(emptyList<GradeRecord>()) }
    }

    /** 填入占位成绩，方便空页面预览，真实导入后会整体覆盖。 */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun seedSamples(courseNames: List<String> = emptyList()) {
        // 优先用课表里真实存在的课程名，课表为空时才退到中性占位
        val names = courseNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val source = when {
            names.size >= 3 -> names.take(6).mapIndexed { index, name ->
                Triple(name, if (index == 0) 4.0 else 3.0, (92.0 - index * 2).coerceAtLeast(60.0))
            }
            else -> listOf(
                Triple("示例课程一", 4.0, 92.0),
                Triple("示例课程二", 3.0, 88.0),
                Triple("示例课程三", 3.5, 95.0),
            )
        }
        val placeholder = source.map { (course, credit, score) ->
            GradeRecord(
                id = Uuid.random().toString(),
                course = course,
                credit = credit,
                score = score,
                term = "示例学期",
            )
        }
        store.edit { preferences ->
            val merged = read(preferences).associateBy { it.course } + placeholder.associateBy { it.course }
            preferences[gradesKey] = Json.encodeToString(merged.values.toList())
        }
    }

    private fun read(preferences: Preferences): List<GradeRecord> =
        preferences[gradesKey]?.let { runCatching { Json.decodeFromString<List<GradeRecord>>(it) }.getOrNull() }.orEmpty()
}

/** 加权平均分与 GPA（4.0 制，简化为分数段映射）。 */
internal fun List<GradeRecord>.weightedAverage(): Double {
    val credits = sumOf { it.credit }
    if (credits <= 0.0) return 0.0
    return sumOf { it.credit * it.score } / credits
}

internal fun List<GradeRecord>.gpa(): Double {
    if (isEmpty()) return 0.0
    return map { record ->
        val point = when {
            record.score >= 90 -> 4.0
            record.score >= 85 -> 3.7
            record.score >= 82 -> 3.3
            record.score >= 78 -> 3.0
            record.score >= 75 -> 2.7
            record.score >= 72 -> 2.3
            record.score >= 68 -> 2.0
            record.score >= 64 -> 1.5
            record.score >= 60 -> 1.0
            else -> 0.0
        }
        point * record.credit
    }.sum() / maxOf(sumOf { it.credit }, 0.001)
}
