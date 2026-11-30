package com.hanjul.planner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 메일 업무 대시보드(v17)가 실제로 만든 QR 내용으로 확인 */
class QrImportTest {
    private val qr1 = "﻿HJQ1 xwkl 1/3\nE\t2026-11-30T09:30\t2026-11-30T10:30\t본부장 보고\t12층 임원회의실\nE\t2026-12-11T18:30\t\t송년회\t"
    private val qr2 = "﻿HJQ1 xwkl 2/3\nT\t2026-11-30T18:00\t연간 교육 계획 초안 작성\nT\t\t팀 워크숍 장소 후보 정리\nP\t\tERP고도화\nS\t2026-11-10\t1\t착수 보고"
    private val qr3 = "﻿HJQ1 xwkl 3/3\nS\t2026-12-12\t0\t설계 리뷰\nP\t\tISO 인증 심사 대응\nS\t2026-12-09\t0\t본심사"

    @Test fun header() {
        val p = QrImport.parsePart(qr2)!!
        assertEquals("xwkl", p.batch); assertEquals(2, p.index); assertEquals(3, p.total)
        assertTrue(p.body.startsWith("T\t"))
        assertNull(QrImport.parsePart("https://example.com"))
        assertNull(QrImport.parsePart("HJQ1 abcd 4/3\nT\t\tx"))
    }

    @Test fun collectsInAnyOrderAndJoinsProjectAcrossCodes() {
        val c = QrImport.Collector()
        c.add(QrImport.parsePart(qr3)!!)
        c.add(QrImport.parsePart(qr1)!!)
        assertFalse(c.complete)
        assertEquals(listOf(2), c.missing)
        assertFalse(c.add(QrImport.parsePart(qr1)!!)) // 같은 장 다시
        c.add(QrImport.parsePart(qr2)!!)
        assertTrue(c.complete)

        val p = QrImport.parse(c.text())
        assertEquals(2, p.events.size)
        val e = p.events[0]
        assertEquals("본부장 보고", e.title); assertEquals(LocalDate.of(2026, 11, 30), e.date)
        assertEquals(LocalTime.of(9, 30), e.time); assertEquals(LocalTime.of(10, 30), e.endTime); assertEquals("12층 임원회의실", e.location)
        assertNull(p.events[1].endTime)

        assertEquals(2, p.tasks.size)
        assertEquals(LocalTime.of(18, 0), p.tasks[0].time)
        assertNull(p.tasks[1].date)

        assertEquals(listOf("ERP고도화", "ISO 인증 심사 대응"), p.projects.map { it.title })
        assertEquals(listOf("착수 보고", "설계 리뷰"), p.projects[0].steps.map { it.title }) // 2장·3장에 걸친 단계
        assertTrue(p.projects[0].steps[0].done)
        assertEquals(LocalDate.of(2026, 12, 12), p.projects[0].steps[1].date)
    }

    @Test fun otherBatchStartsOver() {
        val c = QrImport.Collector()
        c.add(QrImport.parsePart(qr1)!!)
        c.add(QrImport.parsePart("HJQ1 zzzz 1/2\nT\t\t새 묶음")!!)
        assertEquals("zzzz", c.batch); assertEquals(1, c.count)
    }

    @Test fun badLinesAreSkipped() {
        val p = QrImport.parse("E\t잘못된날짜\t\t회의\t\nT\t\t\nS\t\t0\t프로젝트 없는 단계\nX\tfoo")
        assertTrue(p.isEmpty)
    }
}
