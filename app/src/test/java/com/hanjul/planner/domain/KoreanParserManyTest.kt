package com.hanjul.planner.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class KoreanParserManyTest {
    // 2026-12-16 은 수요일
    private val today = LocalDate.of(2026, 12, 16)
    private fun m(s: String) = KoreanParser.parseMany(s, today)

    @Test fun emptyIsNothing() {
        assertEquals(0, m("").size)
        assertEquals(0, m(" \n \n").size)
    }

    @Test fun singleLineIsSameAsParse() {
        val r = m("내일 3시 회의")
        assertEquals(1, r.size)
        assertEquals(KoreanParser.parse("내일 3시 회의", today), r[0])
    }

    @Test fun hospitalScheduleOneLineEach() {
        val text = """
            12/16 18:30 병원 치료
            12/19 16:30 병원 치료
            12/20 10:00 병원 치료
            12/21 18:30
            12/22 18:30 병원 치료 (진료 필수)
            12/24 18:30
            12/25 10:00
            12/29 18:30
            12/30 18:30 (진료 필수)
            1/1 10:00
            1/3 10:00
        """.trimIndent()
        val r = m(text)
        assertEquals(11, r.size)
        r.forEach { assertEquals(ItemType.EVENT, it.type) }
        assertEquals(LocalDate.of(2026, 12, 16), r[0].date)
        assertEquals(LocalTime.of(18, 30), r[0].time)
        assertEquals("병원 치료", r[0].title)
        assertEquals(LocalDate.of(2026, 12, 19), r[1].date)
        assertEquals(LocalTime.of(16, 30), r[1].time)
        assertEquals(LocalTime.of(10, 0), r[2].time)
        // 제목 없는 줄은 바로 앞 일정 제목
        assertEquals("병원 치료", r[3].title)
        assertEquals(LocalDate.of(2026, 12, 21), r[3].date)
        assertEquals("병원 치료 (진료 필수)", r[4].title)
        assertEquals("병원 치료 (진료 필수)", r[5].title)
        // 제목이 "(진료 필수)" 뿐인 줄은 그대로
        assertEquals("(진료 필수)", r[8].title)
        // 해 넘김
        assertEquals(LocalDate.of(2027, 1, 1), r[9].date)
        assertEquals(LocalDate.of(2027, 1, 3), r[10].date)
        assertEquals(LocalTime.of(10, 0), r[10].time)
    }

    @Test fun commaSharedTitle() {
        val r = m("12/16 18:30, 12/19 16:30, 12/20 10:00 병원 치료")
        assertEquals(3, r.size)
        assertEquals(listOf("병원 치료", "병원 치료", "병원 치료"), r.map { it.title })
        assertEquals(listOf(16, 19, 20), r.map { it.date!!.dayOfMonth })
        assertEquals(listOf(LocalTime.of(18, 30), LocalTime.of(16, 30), LocalTime.of(10, 0)), r.map { it.time })
    }

    @Test fun commaEachWithOwnTitle() {
        val r = m("내일 3시 회의, 금요일 7시 저녁 약속")
        assertEquals(2, r.size)
        assertEquals("회의", r[0].title)
        assertEquals("저녁 약속", r[1].title)
        assertEquals(LocalDate.of(2026, 12, 18), r[1].date)
    }

    @Test fun commaWithoutDateStaysOne() {
        val r = m("내일 3시 회의, 강남역")
        assertEquals(1, r.size)
    }

    @Test fun commaInWeeklyRepeatStaysOne() {
        val r = m("매주 월요일, 수요일 9시 운동")
        assertEquals(1, r.size)
        assertEquals(Repeat.WEEKLY, r[0].repeat)
    }

    @Test fun projectSyntaxStaysOne() {
        val r = m("이사 준비: 짐 싸기 12/20, 업체 예약 12/22")
        assertEquals(1, r.size)
        assertEquals(ItemType.PROJECT, r[0].type)
        assertEquals(2, r[0].steps.size)
    }

    @Test fun linesMixedWithProject() {
        val r = m("내일 3시 회의\n이사 준비: 짐 싸기, 업체 예약\n금요일까지 보고서")
        assertEquals(3, r.size)
        assertEquals(listOf(ItemType.EVENT, ItemType.PROJECT, ItemType.TASK), r.map { it.type })
    }
}
