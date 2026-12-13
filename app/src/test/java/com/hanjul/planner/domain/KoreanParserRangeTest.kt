package com.hanjul.planner.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 여러 날 일정(기간) 입력 */
class KoreanParserRangeTest {
    // 2026-11-25 은 수요일
    private val today = LocalDate.of(2026, 11, 25)
    private fun p(s: String) = KoreanParser.parse(s, today)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private fun range(input: String, start: LocalDate, end: LocalDate, title: String) {
        val r = p(input)
        assertEquals(input, start, r.date)
        assertEquals(input, end, r.endDate)
        assertEquals(input, title, r.title)
        assertEquals(input, ItemType.EVENT, r.type)
        assertEquals(input, false, r.isDeadline)
    }

    @Test fun monthDayForms() {
        val s = d(2027, 1, 4); val e = d(2027, 1, 6)
        range("1월4일에서 6일 출장", s, e, "출장")
        range("1월4-6일 출장", s, e, "출장")
        range("1월4일~6일 출장", s, e, "출장")
        range("1월 4일 ~ 1월 6일 출장", s, e, "출장")
        range("1월4일부터 6일까지 출장", s, e, "출장")
        range("1월 4일부터 1월 6일까지 출장", s, e, "출장")
        range("출장 1월4일-1월6일", s, e, "출장")
        range("1월4일~6 출장", s, e, "출장")
    }

    @Test fun numericForms() {
        val s = d(2027, 1, 4); val e = d(2027, 1, 6)
        range("1/4~1/6 출장", s, e, "출장")
        range("1/4-1/6 출장", s, e, "출장")
        range("1/4~6 출장", s, e, "출장")
        range("1.4~1.6 출장", s, e, "출장")
        range("2027.1.4~2027.1.6 출장", s, e, "출장")
        range("2027년 1월 4일 ~ 6일 출장", s, e, "출장")
        range("2027-01-04~2027-01-06 출장", s, e, "출장")
    }

    @Test fun crossYearAndMonth() {
        range("12월30일~1월2일 여행", d(2026, 12, 30), d(2027, 1, 2), "여행")
        range("12/30-1/2 여행", d(2026, 12, 30), d(2027, 1, 2), "여행")
        range("11월30일~2일 여행", d(2026, 11, 30), d(2026, 12, 2), "여행")
    }

    @Test fun dayOnly() {
        range("27~29일 워크숍", d(2026, 11, 27), d(2026, 11, 29), "워크숍")
        range("27일-29일 워크숍", d(2026, 11, 27), d(2026, 11, 29), "워크숍")
        // 이번 달 4~6일은 지났으니 다음 달
        range("4일부터 6일까지 휴가", d(2026, 12, 4), d(2026, 12, 6), "휴가")
        range("4일에서 6일 휴가", d(2026, 12, 4), d(2026, 12, 6), "휴가")
    }

    @Test fun weekdays() {
        range("이번주 목~금 출장", d(2026, 11, 26), d(2026, 11, 27), "출장")
        range("이번 주 목요일부터 금요일까지 출장", d(2026, 11, 26), d(2026, 11, 27), "출장")
        range("다음주 월요일부터 수요일까지 교육", d(2026, 11, 30), d(2026, 12, 2), "교육")
        range("다음주 화-목 교육", d(2026, 12, 1), d(2026, 12, 3), "교육")
        range("월~수 교육", d(2026, 11, 30), d(2026, 12, 2), "교육")
        range("금~일 캠핑", d(2026, 11, 27), d(2026, 11, 29), "캠핑")
    }

    @Test fun durations() {
        range("1월4일부터 3일간 출장", d(2027, 1, 4), d(2027, 1, 6), "출장")
        range("1월4일 2박3일 여행", d(2027, 1, 4), d(2027, 1, 6), "여행")
        range("내일부터 3일 동안 휴가", d(2026, 11, 26), d(2026, 11, 28), "휴가")
    }

    @Test fun rangeWithTime() {
        val r = p("1월4일~6일 오전 9시 워크숍")
        assertEquals(d(2027, 1, 4), r.date)
        assertEquals(d(2027, 1, 6), r.endDate)
        assertEquals(LocalTime.of(9, 0), r.time)
        assertEquals("워크숍", r.title)
    }

    @Test fun notRanges() {
        p("3시~5시 회의").let { assertNull(it.endDate); assertEquals(LocalTime.of(17, 0), it.endTime) }
        p("12/1까지 보고서").let { assertNull(it.endDate); assertEquals(ItemType.TASK, it.type); assertEquals(true, it.isDeadline) }
        p("12월 3일 회의").let { assertNull(it.endDate); assertEquals(d(2026, 12, 3), it.date) }
        p("월요일 회의").let { assertNull(it.endDate) }
        p("수학 숙제").let { assertNull(it.endDate); assertNull(it.date) }
    }
}
