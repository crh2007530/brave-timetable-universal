package com.xingheyuzhuan.shiguangschedule.data.campus.period

import com.xingheyuzhuan.shiguangschedule.data.campus.device.CampusCredentialStore
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * 纯本地经期记录与预测模型：
 * 数据仅保存在设备本地存储，绝不产生任何网络请求。
 */
@Serializable
internal data class PeriodRecord(
    val startDate: String,      // YYYY-MM-DD
    val endDate: String = "",   // 可选 YYYY-MM-DD，留空则按默认经期天数估算
    val flow: String = "",      // 少 / 中 / 多
    val symptom: String = "",   // 如 舒适 / 轻微不适 / 痛经 / 疲惫
)

@Serializable
internal data class PeriodTrackerState(
    val cycleDays: Int = 28,
    val periodDays: Int = 5,
    val hiddenOnCampus: Boolean = false,
    val records: List<PeriodRecord> = emptyList(),
)

internal enum class PeriodDayKind {
    RECORDED,
    PREDICTED_PERIOD,
    OVULATION_DAY,
    FERTILE_WINDOW,
    NORMAL,
}

internal data class PeriodPrediction(
    val effectiveCycleDays: Int,
    val effectivePeriodDays: Int,
    val nextPeriodStart: LocalDate?,
    val nextOvulationDay: LocalDate?,
    val headline: String,
    val subline: String,
    val tip: String,
    val isInPeriodNow: Boolean,
    val activeRecordStart: LocalDate?,
)

internal object PeriodPredictor {

    /**
     * 结合最近 3 次真实周期长度平滑计算个人平均周期（过滤 18–55 天外异常值）。
     */
    fun effectiveCycleLength(state: PeriodTrackerState): Int {
        val starts = sortedStarts(state)
        if (starts.size < 2) return state.cycleDays.coerceIn(21, 45)
        val intervals = starts.zipWithNext { a, b -> a.daysUntil(b) }
            .filter { it in 18..55 }
            .takeLast(3)
        if (intervals.isEmpty()) return state.cycleDays.coerceIn(21, 45)
        return intervals.average().roundToInt().coerceIn(21, 45)
    }

    fun effectivePeriodLength(state: PeriodTrackerState): Int {
        val durations = state.records.mapNotNull { rec ->
            val s = parseDate(rec.startDate) ?: return@mapNotNull null
            val e = parseDate(rec.endDate) ?: return@mapNotNull null
            val len = s.daysUntil(e) + 1
            len.takeIf { it in 2..10 }
        }.takeLast(3)
        if (durations.isEmpty()) return state.periodDays.coerceIn(2, 10)
        return durations.average().roundToInt().coerceIn(2, 10)
    }

    fun predict(state: PeriodTrackerState, today: LocalDate): PeriodPrediction {
        val cycleLen = effectiveCycleLength(state)
        val periodLen = effectivePeriodLength(state)
        val parsed = state.records.mapNotNull { rec ->
            val s = parseDate(rec.startDate) ?: return@mapNotNull null
            val e = parseDate(rec.endDate)
            Triple(rec, s, e)
        }.sortedBy { it.second }

        val latest = parsed.lastOrNull()
        if (latest == null) {
            return PeriodPrediction(
                effectiveCycleDays = cycleLen,
                effectivePeriodDays = periodLen,
                nextPeriodStart = null,
                nextOvulationDay = null,
                headline = "尚未记录经期",
                subline = "记录一次开始日期即可预测未来 3 个月周期",
                tip = "数据仅存本机，可随时一键隐藏。",
                isInPeriodNow = false,
                activeRecordStart = null,
            )
        }

        val (_, lastStart, lastEnd) = latest
        val estimatedEnd = lastEnd ?: lastStart.plus(periodLen - 1, DateTimeUnit.DAY)
        val inPeriodNow = today >= lastStart && today <= estimatedEnd
        val nextStart = lastStart.plus(cycleLen, DateTimeUnit.DAY)
        val nextOvulation = nextStart.minus(14, DateTimeUnit.DAY)
        val daysToNext = today.daysUntil(nextStart)

        val (headline, subline, tip) = when {
            inPeriodNow -> {
                val dayIndex = lastStart.daysUntil(today) + 1
                Triple(
                    "经期第 $dayIndex 天",
                    "预计下次：$nextStart（周期 $cycleLen 天）",
                    "注意腹部保暖，多喝温水，少吃生冷食物，早点休息。",
                )
            }
            daysToNext in 1..3 -> Triple(
                "距离下次经期 $daysToNext 天",
                "预计 $nextStart 开始 · 周期 $cycleLen 天",
                "经期快到了，记得书包里提前备好卫生巾和暖宝宝。",
            )
            daysToNext == 0 -> Triple(
                "预计今天来经期",
                "按平均周期 $cycleLen 天推算",
                "如今天已来，点下方「经期来了」即可自动校准周期。",
            )
            daysToNext < 0 -> {
                val late = -daysToNext
                Triple(
                    "预计已推迟 $late 天",
                    "原预计 $nextStart · 周期 $cycleLen 天",
                    "熬夜、换季或考试压力都会影响周期，放轻松，来了再记录即可。",
                )
            }
            today in nextOvulation.minus(5, DateTimeUnit.DAY)..nextOvulation.plus(1, DateTimeUnit.DAY) -> Triple(
                "距离下次经期 $daysToNext 天",
                "当前处于预计排卵窗口 · 排卵日约 $nextOvulation",
                "近期精力较好，适合安排复习和适量运动，注意规律作息。",
            )
            else -> Triple(
                "距离下次经期 $daysToNext 天",
                "预计 $nextStart 开始 · 周期 $cycleLen 天",
                "状态平稳期，可提前对照月历规划体测、考试与出游安排。",
            )
        }

        return PeriodPrediction(
            effectiveCycleDays = cycleLen,
            effectivePeriodDays = periodLen,
            nextPeriodStart = nextStart,
            nextOvulationDay = nextOvulation,
            headline = headline,
            subline = subline,
            tip = tip,
            isInPeriodNow = inPeriodNow,
            activeRecordStart = if (inPeriodNow) lastStart else null,
        )
    }

    /** 判断某一天在月历上的状态（支持向前向后看多月预测）。 */
    fun dayKind(state: PeriodTrackerState, date: LocalDate): PeriodDayKind {
        val periodLen = effectivePeriodLength(state)
        val cycleLen = effectiveCycleLength(state)
        val parsed = state.records.mapNotNull { rec ->
            val s = parseDate(rec.startDate) ?: return@mapNotNull null
            val e = parseDate(rec.endDate) ?: s.plus(periodLen - 1, DateTimeUnit.DAY)
            s to e
        }.sortedBy { it.first }

        if (parsed.any { (s, e) -> date >= s && date <= e }) {
            return PeriodDayKind.RECORDED
        }
        val lastStart = parsed.lastOrNull()?.first ?: return PeriodDayKind.NORMAL
        if (date <= lastStart) return PeriodDayKind.NORMAL

        // 推算未来 6 个周期（覆盖半年规划）
        for (cycleIdx in 1..6) {
            val predStart = lastStart.plus(cycleLen * cycleIdx, DateTimeUnit.DAY)
            val predEnd = predStart.plus(periodLen - 1, DateTimeUnit.DAY)
            if (date in predStart..predEnd) return PeriodDayKind.PREDICTED_PERIOD

            val ovu = predStart.minus(14, DateTimeUnit.DAY)
            if (date == ovu) return PeriodDayKind.OVULATION_DAY
            if (date in ovu.minus(5, DateTimeUnit.DAY)..ovu.plus(1, DateTimeUnit.DAY)) {
                return PeriodDayKind.FERTILE_WINDOW
            }
        }
        return PeriodDayKind.NORMAL
    }

    private fun sortedStarts(state: PeriodTrackerState): List<LocalDate> =
        state.records.mapNotNull { parseDate(it.startDate) }.distinct().sorted()

    internal fun parseDate(raw: String): LocalDate? =
        runCatching { if (raw.isBlank()) null else LocalDate.parse(raw.trim()) }.getOrNull()
}

internal object PeriodTrackerStore {
    private const val NAMESPACE = "period.tracker"
    private const val KEY_JSON = "state"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(store: CampusCredentialStore): PeriodTrackerState {
        val raw = store.read(NAMESPACE)[KEY_JSON].orEmpty()
        if (raw.isBlank()) return PeriodTrackerState()
        return runCatching { json.decodeFromString<PeriodTrackerState>(raw) }.getOrDefault(PeriodTrackerState())
    }

    fun save(store: CampusCredentialStore, state: PeriodTrackerState) {
        val cleaned = state.copy(
            cycleDays = state.cycleDays.coerceIn(21, 45),
            periodDays = state.periodDays.coerceIn(2, 10),
            records = state.records
                .filter { PeriodPredictor.parseDate(it.startDate) != null }
                .distinctBy { it.startDate }
                .sortedBy { it.startDate }
                .takeLast(36),
        )
        store.write(NAMESPACE, mapOf(KEY_JSON to json.encodeToString(cleaned)))
    }
}
