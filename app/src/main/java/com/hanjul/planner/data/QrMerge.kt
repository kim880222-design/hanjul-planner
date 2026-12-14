package com.hanjul.planner.data

import com.hanjul.planner.domain.ItemType

/**
 * QR로 받은 내용을 지금 앱에 있는 항목과 맞춰 볼 계획을 세운다. (DB를 건드리지 않아 테스트하기 쉽다)
 * - 고유 번호(extId)가 같은 항목이 있으면: 바뀐 내용으로 고친다 (날짜를 옮긴 일정도 하나로 유지)
 * - 번호로 못 찾으면 예전 방식(같은 제목·날짜·시각)으로 찾고, 찾으면 번호만 붙여 둔다
 * - 둘 다 없으면 새로 만든다
 * 폰에서 완료한 것은 완료로 남긴다.
 */
object QrMerge {
    data class StepPlan(val inserts: List<Step>, val updates: List<Step>)
    data class ProjectPlan(val existing: Item?, val update: Item?, val insert: Item?, val steps: StepPlan)
    data class Plan(
        val inserts: List<Item>,
        val updates: List<Item>,
        val projects: List<ProjectPlan>,
        val added: Int,
        val changed: Int,
        val skipped: Int,
    )

    fun plan(items: List<Item>, steps: List<Step>, p: QrImport.Payload): Plan {
        val inserts = ArrayList<Item>()
        val updates = ArrayList<Item>()
        val projects = ArrayList<ProjectPlan>()
        var added = 0
        var changed = 0
        var skipped = 0
        // 같은 항목을 한 번에 두 번 고치지 않도록 지금 상태를 들고 간다
        val cur = items.associateBy { it.id }.toMutableMap()
        fun upd(old: Item, new: Item) {
            if (new == old) return
            cur[old.id] = new
            updates.removeAll { it.id == old.id }; updates += new
        }

        for (e in p.events) {
            val byId = e.id?.let { id -> cur.values.firstOrNull { it.type == ItemType.EVENT && it.extId == id } }
            if (byId != null) {
                val n = byId.copy(title = e.title, date = e.date, endDate = e.endDate, time = e.time, endTime = e.endTime, location = e.location,
                    remindBefore = if (byId.time == null && e.time != null && byId.remindBefore == 0) 30 else byId.remindBefore)
                if (n != byId) { upd(byId, n); changed++ } else skipped++
                continue
            }
            val same = cur.values.firstOrNull { it.type == ItemType.EVENT && it.title == e.title && it.date == e.date && it.time == e.time && (e.id == null || it.extId == null) }
            if (same != null) {
                // 장소가 비어 있으면 채워 둔다 (예전 버전은 장소를 못 넣었음)
                val n = same.copy(extId = e.id ?: same.extId, location = same.location.ifEmpty { e.location })
                if (n != same) upd(same, n)
                skipped++; continue
            }
            inserts += Item(type = ItemType.EVENT, title = e.title, location = e.location, date = e.date, endDate = e.endDate, time = e.time,
                endTime = e.endTime, remindBefore = if (e.time != null) 30 else 0, extId = e.id)
            added++
        }

        for (t in p.tasks) {
            val byId = t.id?.let { id -> cur.values.firstOrNull { it.type == ItemType.TASK && it.extId == id } }
            if (byId != null) {
                val n = byId.copy(title = t.title, date = t.date, time = t.time)
                if (n != byId) { upd(byId, n); changed++ } else skipped++
                continue
            }
            val same = cur.values.firstOrNull { it.type == ItemType.TASK && it.title == t.title && it.date == t.date && (t.id == null || it.extId == null) }
            if (same != null) {
                if (t.id != null) upd(same, same.copy(extId = t.id))
                skipped++; continue
            }
            inserts += Item(type = ItemType.TASK, title = t.title, date = t.date, time = t.time, remindBefore = 0, extId = t.id)
            added++
        }

        for (pr in p.projects) {
            val byId = pr.id?.let { id -> cur.values.firstOrNull { it.type == ItemType.PROJECT && it.extId == id } }
            val byTitle = if (byId == null) cur.values.firstOrNull {
                it.type == ItemType.PROJECT && it.title == pr.title && !it.done && (pr.id == null || it.extId == null)
            } else null
            val existing = byId ?: byTitle
            var update: Item? = null
            var insert: Item? = null
            if (existing == null) {
                insert = Item(type = ItemType.PROJECT, title = pr.title, date = pr.date, remindBefore = 0, extId = pr.id)
                added++
            } else {
                val n = existing.copy(title = pr.title, extId = pr.id ?: existing.extId)
                if (n != existing) {
                    update = n; cur[existing.id] = n
                    if (n.title != existing.title) changed++
                }
            }

            val have = if (existing != null) steps.filter { it.projectId == existing.id } else emptyList()
            val stepCur = have.associateBy { it.id }.toMutableMap()
            val stepUpdates = LinkedHashMap<Long, Step>()
            val stepInserts = ArrayList<Step>()
            var pos = (have.maxOfOrNull { it.position } ?: -1) + 1
            for (s in pr.steps) {
                val sById = s.id?.let { id -> stepCur.values.firstOrNull { it.extId == id } }
                val sSame = sById ?: stepCur.values.firstOrNull { it.title == s.title && (s.id == null || it.extId == null) }
                if (sSame == null) {
                    stepInserts += Step(projectId = existing?.id ?: 0, title = s.title, position = pos++, done = s.done, date = s.date, extId = s.id)
                    added++; continue
                }
                val n = if (sById != null) sSame.copy(title = s.title, date = s.date, done = sSame.done || s.done)
                else sSame.copy(done = sSame.done || s.done, extId = s.id ?: sSame.extId)
                if (n != sSame) {
                    stepCur[sSame.id] = n; stepUpdates[sSame.id] = n
                    if (n.title != sSame.title || n.date != sSame.date || n.done != sSame.done) changed++ else skipped++
                } else skipped++
            }
            projects += ProjectPlan(existing, update, insert, StepPlan(stepInserts, stepUpdates.values.toList()))
        }
        return Plan(inserts, updates, projects, added, changed, skipped)
    }
}
