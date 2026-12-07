package com.xingheyuzhuan.shiguangschedule.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Named
import org.koin.core.annotation.Single

@Serializable
data class SchoolExam(
    val course: String,
    val date: String,
    val time: String,
    val room: String,
    val details: List<ExamDetail>,
    val seat: String = "",
)

@Serializable
data class ExamDetail(val label: String, val value: String)

@Single
class SchoolExamRepository(@Named("SchoolExamCache") private val store: DataStore<Preferences>) {
    private val examsKey = stringPreferencesKey("latest_school_exams")
    private val browserExamsKey = stringPreferencesKey("browser_school_exams")

    val exams = store.data.map { preferences ->
        val school = read(preferences[examsKey])
        val browser = read(preferences[browserExamsKey])
        (school + browser).distinctBy { it.identity() }.sortedWith(
            compareBy<SchoolExam>({ it.date.isBlank() }, { it.date }, { it.time }, { it.course })
        )
    }.distinctUntilChanged()

    /** 填入占位示例考试，方便空页面预览，真实导入后会整体覆盖。 */
    suspend fun seedSamples(courseNames: List<String> = emptyList()) {
        val names = courseNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (names.isNotEmpty()) {
            val base = kotlin.time.Clock.System.now()
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
            replace(
                names.take(6).mapIndexed { index, name ->
                    SchoolExam(
                        course = name,
                        date = base.plus(14 + index * 3, kotlinx.datetime.DateTimeUnit.DAY).toString(),
                        time = if (index % 2 == 0) "09:00~11:00" else "14:00~16:00",
                        room = "待公布",
                        details = listOf(ExamDetail("备注", "按课表生成的占位安排")),
                    )
                }
            )
            return
        }
        val today = kotlin.time.Clock.System.now()
            .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date
        replace(
            listOf(
                SchoolExam(
                    course = "示例科目一",
                    date = today.plus(14, kotlinx.datetime.DateTimeUnit.DAY).toString(),
                    time = "09:00~11:00",
                    room = "示例楼-A01",
                    details = listOf(ExamDetail("备注", "占位数据"))
                ),
                SchoolExam(
                    course = "示例科目二",
                    date = today.plus(21, kotlinx.datetime.DateTimeUnit.DAY).toString(),
                    time = "14:00~16:00",
                    room = "示例楼-A02",
                    details = listOf(ExamDetail("备注", "占位数据"))
                )
            )
        )
    }
    suspend fun replace(exams: List<SchoolExam>) {
        val snapshot = Json.encodeToString(exams)
        store.edit { preferences ->
            if (preferences[examsKey] != snapshot) preferences[examsKey] = snapshot
        }
    }

    private fun read(json: String?): List<SchoolExam> =
        json?.let { Json.decodeFromString<List<SchoolExam>>(it) }.orEmpty()

    private fun SchoolExam.identity() = listOf(course, date, time.replace('~', '-').replace('～', '-'), room)
}

internal fun decodeSchoolExams(result: String?): List<SchoolExam>? =
    result?.takeUnless { it.isBlank() || it == "null" }
        ?.let { raw ->
            Json.decodeFromString<List<SchoolExam>>(raw)
                // 座位号有时被教务塞进「考试情况」这类明细里，兜底再抠一次
                .map { exam -> if (exam.seat.isNotBlank()) exam else exam.copy(seat = seatFromDetails(exam)) }
                .distinct()
        }

/** 从明细文本里抠座位号，例如「座位号：12」「座号 08」「座次 3-12」。 */
private val SEAT_IN_TEXT = Regex("""(?:座位号|座号|座位|座次)\s*[:：]?\s*([0-9]{1,4}|[A-Za-z]-?[0-9]{1,3})""")

private fun seatFromDetails(exam: SchoolExam): String {
    exam.details.forEach { detail ->
        SEAT_IN_TEXT.find(detail.value)?.let { return it.groupValues[1] }
        SEAT_IN_TEXT.find(detail.label)?.let { return it.groupValues[1] }
    }
    return ""
}
