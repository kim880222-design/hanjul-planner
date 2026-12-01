package com.hanjul.planner.data

import com.hanjul.planner.domain.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class QrMergeTest {
    private val d3 = LocalDate.of(2026, 12, 3)
    private val d4 = LocalDate.of(2026, 12, 4)
    private fun payload(text: String) = QrImport.parse(text)

    @Test fun parsesIdColumn() {
        val p = payload("E\t2026-12-03T09:00\t\t주간회의\t3층\tmab12cd\nT\t\t보고서\tmx9\nP\t\t이사\tmp1\nS\t\t0\t짐 싸기\tms1\nS\t\t0\t예약")
        assertEquals("mab12cd", p.events[0].id)
        assertEquals("mx9", p.tasks[0].id)
        assertEquals("mp1", p.projects[0].id)
        assertEquals("ms1", p.projects[0].steps[0].id)
        assertNull(p.projects[0].steps[1].id)
    }

    @Test fun movedEventIsUpdatedNotDuplicated() {
        val old = Item(id = 1, type = ItemType.EVENT, title = "주간회의", date = d3, time = LocalTime.of(9, 0), extId = "m1", location = "3층")
        val plan = QrMerge.plan(listOf(old), emptyList(), payload("E\t2026-12-04T10:00\t\t주간회의\t4층\tm1"))
        assertTrue(plan.inserts.isEmpty())
        assertEquals(1, plan.changed)
        val n = plan.updates.single()
        assertEquals(1L, n.id); assertEquals(d4, n.date); assertEquals(LocalTime.of(10, 0), n.time); assertEquals("4층", n.location)
    }

    @Test fun unchangedIsSkipped() {
        val old = Item(id = 1, type = ItemType.EVENT, title = "주간회의", date = d3, time = LocalTime.of(9, 0), extId = "m1", location = "3층")
        val plan = QrMerge.plan(listOf(old), emptyList(), payload("E\t2026-12-03T09:00\t\t주간회의\t3층\tm1"))
        assertTrue(plan.updates.isEmpty() && plan.inserts.isEmpty())
        assertEquals(1, plan.skipped)
    }

    @Test fun oldItemWithoutIdGetsIdAttached() {
        // 예전 QR(번호 없음)로 들어온 일정 → 새 QR에서 번호가 붙음 → 다음부터 번호로 찾는다
        val old = Item(id = 1, type = ItemType.EVENT, title = "주간회의", date = d3, time = LocalTime.of(9, 0))
        val plan = QrMerge.plan(listOf(old), emptyList(), payload("E\t2026-12-03T09:00\t\t주간회의\t3층\tm1"))
        assertEquals("m1", plan.updates.single().extId)
        assertTrue(plan.inserts.isEmpty())
        assertEquals("3층", plan.updates.single().location) // 예전에 못 들어간 장소도 채움
    }

    @Test fun oldQrWithoutIdKeepsTitleDateRule() {
        val old = Item(id = 1, type = ItemType.TASK, title = "보고서", date = d3)
        val plan = QrMerge.plan(listOf(old), emptyList(), payload("T\t2026-12-03\t보고서\nT\t2026-12-04\t보고서"))
        assertEquals(1, plan.skipped)
        assertEquals(d4, plan.inserts.single().date)
        assertNull(plan.inserts.single().extId)
    }

    @Test fun doneOnPhoneStaysDone() {
        val old = Item(id = 1, type = ItemType.TASK, title = "보고서", date = d3, extId = "t1", done = true)
        val plan = QrMerge.plan(listOf(old), emptyList(), payload("T\t2026-12-04\t보고서 v2\tt1"))
        val n = plan.updates.single()
        assertTrue(n.done); assertEquals("보고서 v2", n.title)
    }

    @Test fun projectStepsUpdatedByIdAndAdded() {
        val pr = Item(id = 5, type = ItemType.PROJECT, title = "이사", extId = "p1")
        val s1 = Step(id = 10, projectId = 5, title = "짐 싸기", position = 0, extId = "s1")
        val s2 = Step(id = 11, projectId = 5, title = "예약", position = 1, done = true)
        val plan = QrMerge.plan(listOf(pr), listOf(s1, s2),
            payload("P\t\t이사 준비\tp1\nS\t2026-12-04\t0\t짐 싸기(박스)\ts1\nS\t\t0\t예약\ts2\nS\t\t0\t주소 변경\ts3"))
        val pp = plan.projects.single()
        assertEquals(5L, pp.existing?.id)
        assertEquals("이사 준비", pp.update?.title)
        val ups = pp.steps.updates.associateBy { it.id }
        assertEquals("짐 싸기(박스)", ups[10L]?.title); assertEquals(d4, ups[10L]?.date)
        assertEquals("s2", ups[11L]?.extId); assertTrue(ups[11L]!!.done) // 폰에서 끝낸 단계는 그대로 완료
        assertEquals(listOf("주소 변경"), pp.steps.inserts.map { it.title })
        assertEquals(2, pp.steps.inserts.single().position)
    }

    @Test fun newProjectIsInserted() {
        val plan = QrMerge.plan(emptyList(), emptyList(), payload("P\t\t새 일\tp9\nS\t\t0\t하나\ts9"))
        val pp = plan.projects.single()
        assertNull(pp.existing)
        assertEquals("p9", pp.insert?.extId)
        assertEquals("s9", pp.steps.inserts.single().extId)
    }
}
