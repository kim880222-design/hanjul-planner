package com.hanjul.planner.data

import com.hanjul.planner.domain.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** 여러 날 일정 (1월 4일 ~ 6일) */
class MultiDayTest {
    private val trip = Item(id = 9, type = ItemType.EVENT, title = "출장",
        date = LocalDate.of(2027, 1, 4), endDate = LocalDate.of(2027, 1, 6))

    @Test fun showsOnEveryDay() {
        for (day in 3..7) {
            val on = Agenda.eventsOn(listOf(trip), LocalDate.of(2027, 1, day)).isNotEmpty()
            assertEquals("1월 ${day}일", day in 4..6, on)
        }
        assertEquals(2, Agenda.dayIndex(trip, LocalDate.of(2027, 1, 5)))
        assertNull(Agenda.dayIndex(trip.copy(endDate = null), LocalDate.of(2027, 1, 4)))
    }

    @Test fun calendarMarkersCoverRange() {
        // 달력이 1월 5일부터 보여도 앞에서 시작한 일정이 표시된다
        val m = Agenda.markers(listOf(trip), emptyList(), LocalDate.of(2027, 1, 5), LocalDate.of(2027, 2, 6))
        assertEquals(setOf(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 6)), m.keys)
    }

    @Test fun exportEndIsLastDay() {
        val j = PcExport.build(listOf(trip), emptyList(), LocalDate.of(2026, 12, 13), LocalDateTime.of(2026, 12, 13, 9, 0))
        assertTrue(j, j.contains("\"start\":\"2027-01-04\",\"end\":\"2027-01-06\""))
    }

    @Test fun qrEventSpanningDays() {
        val p = QrImport.parse("E\t2027-01-04\t2027-01-06\t출장\t부산\nE\t2027-01-08T09:00\t2027-01-08T10:00\t회의\t")
        assertEquals(LocalDate.of(2027, 1, 6), p.events[0].endDate)
        assertNull(p.events[1].endDate)
        val plan = QrMerge.plan(emptyList(), emptyList(), p)
        assertEquals(LocalDate.of(2027, 1, 6), plan.inserts.first { it.title == "출장" }.endDate)
    }
}
