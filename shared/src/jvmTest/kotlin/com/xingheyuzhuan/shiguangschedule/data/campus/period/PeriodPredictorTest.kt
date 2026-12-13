package com.xingheyuzhuan.shiguangschedule.data.campus.period

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeriodPredictorTest {

    @Test
    fun adaptiveCycleLength_averagesRecentValidIntervals() {
        val state = PeriodTrackerState(
            cycleDays = 28,
            periodDays = 5,
            records = listOf(
                PeriodRecord(startDate = "2026-09-01", endDate = "2026-09-05"),
                PeriodRecord(startDate = "2026-10-01", endDate = "2026-10-06"), // 30 天
                PeriodRecord(startDate = "2026-10-31", endDate = "2026-11-04"), // 30 天
            ),
        )
        assertEquals(30, PeriodPredictor.effectiveCycleLength(state))
        assertEquals(5, PeriodPredictor.effectivePeriodLength(state))

        val pred = PeriodPredictor.predict(state, LocalDate(2026, 11, 20))
        assertFalse(pred.isInPeriodNow)
        assertEquals(LocalDate(2026, 11, 30), pred.nextPeriodStart)
        assertEquals(LocalDate(2026, 11, 16), pred.nextOvulationDay)
        assertTrue(pred.headline.contains("10"))
    }

    @Test
    fun dayKind_marksRecordedPredictedAndOvulationDays() {
        val state = PeriodTrackerState(
            cycleDays = 28,
            periodDays = 5,
            records = listOf(
                PeriodRecord(startDate = "2026-11-01", endDate = "2026-11-05"),
            ),
        )
        assertEquals(PeriodDayKind.RECORDED, PeriodPredictor.dayKind(state, LocalDate(2026, 11, 3)))
        assertEquals(PeriodDayKind.OVULATION_DAY, PeriodPredictor.dayKind(state, LocalDate(2026, 11, 15)))
        assertEquals(PeriodDayKind.FERTILE_WINDOW, PeriodPredictor.dayKind(state, LocalDate(2026, 11, 12)))
        assertEquals(PeriodDayKind.PREDICTED_PERIOD, PeriodPredictor.dayKind(state, LocalDate(2026, 11, 29)))
        assertEquals(PeriodDayKind.PREDICTED_PERIOD, PeriodPredictor.dayKind(state, LocalDate(2026, 12, 3)))
        assertEquals(PeriodDayKind.NORMAL, PeriodPredictor.dayKind(state, LocalDate(2026, 11, 8)))
    }

    @Test
    fun inPeriod_detectedCorrectly() {
        val state = PeriodTrackerState(
            cycleDays = 28,
            periodDays = 5,
            records = listOf(PeriodRecord(startDate = "2026-12-12")),
        )
        val pred = PeriodPredictor.predict(state, LocalDate(2026, 12, 13))
        assertTrue(pred.isInPeriodNow)
        assertEquals("经期第 2 天", pred.headline)
    }
}
