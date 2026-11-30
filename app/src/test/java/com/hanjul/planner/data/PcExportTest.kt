package com.hanjul.planner.data

import com.hanjul.planner.domain.DayMask
import com.hanjul.planner.domain.ItemType
import com.hanjul.planner.domain.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PcExportTest {
    private val today = LocalDate.of(2026, 11, 30) // 월요일
    private val now = LocalDateTime.of(2026, 11, 30, 9, 0)

    private fun build(items: List<Item>, steps: List<Step> = emptyList()) = PcExport.build(items, steps, today, now)

    @Test fun singleEventWithTime() {
        val j = build(listOf(Item(id = 5, type = ItemType.EVENT, title = "팀 \"회의\"", date = LocalDate.of(2026, 12, 3),
            time = LocalTime.of(16, 0), endTime = LocalTime.of(17, 30))))
        assertTrue(j.contains("\"format\":\"hanjul-planner-export\""))
        assertTrue(j.contains("{\"id\":\"hj-5\",\"title\":\"팀 \\\"회의\\\"\",\"start\":\"2026-12-03T16:00\",\"end\":\"2026-12-03T17:30\""))
    }

    @Test fun weeklyEventIsExpanded() {
        val j = build(listOf(Item(id = 7, type = ItemType.EVENT, title = "주간회의", date = LocalDate.of(2026, 11, 2),
            time = LocalTime.of(9, 0), repeat = Repeat.WEEKLY, repeatDays = DayMask.of(DayOfWeek.MONDAY))))
        assertTrue(j.contains("\"id\":\"hj-7-20261130\""))
        assertTrue(j.contains("\"id\":\"hj-7-20261207\""))
        assertTrue(j.contains("\"id\":\"hj-7-20261102\"")) // 30일 전까지
        assertFalse(j.contains("\"id\":\"hj-7-20261026\"")) // 시작 전
        assertTrue(j.contains("반복: 매주 월"))
    }

    @Test fun projectWithSteps() {
        val j = build(
            listOf(Item(id = 9, type = ItemType.PROJECT, title = "이사 준비")),
            listOf(Step(id = 2, projectId = 9, title = "업체 예약", position = 1, date = LocalDate.of(2026, 12, 4)),
                Step(id = 1, projectId = 9, title = "짐 싸기", position = 0, done = true)),
        )
        assertTrue(j.contains("\"steps\":[{\"id\":\"hj-s1\",\"title\":\"짐 싸기\",\"due\":null,\"done\":true},{\"id\":\"hj-s2\",\"title\":\"업체 예약\",\"due\":\"2026-12-04\",\"done\":false}]"))
    }

    @Test fun monthlyTaskUsesNextDate() {
        val j = build(listOf(Item(id = 3, type = ItemType.TASK, title = "월세", date = LocalDate.of(2026, 10, 25), repeat = Repeat.MONTHLY)))
        assertTrue(j.contains("\"due\":\"2026-12-25\""))
    }

    @Test fun escapesControlChars() {
        assertEquals("\"a\\nb\\\\c\\u0001\"", PcExport.str("a\nb\\c\u0001"))
    }
}
