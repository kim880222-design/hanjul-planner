package com.hanjul.planner.data

import java.time.LocalDate
import java.time.LocalTime

/**
 * 폐쇄망 PC의 "메일 업무 대시보드 > 폰으로 보내기"가 만든 QR 코드를 해석한다.
 *
 * QR 한 장:  "HJQ1 <묶음번호> <k>/<n>\n<내용 일부>"
 * 내용(여러 장을 순서대로 이은 것)은 줄마다 탭으로 칸을 나눈다.
 *   E  시작  끝  제목  장소  [번호]     일정 (시작/끝: YYYY-MM-DD 또는 YYYY-MM-DDTHH:mm, 끝은 빈칸 가능)
 *   T  마감  제목  [번호]                할 일 (마감은 빈칸 가능)
 *   P  마감  이름  [번호]                프로젝트
 *   S  마감  완료(0/1)  제목  [번호]      바로 위 프로젝트의 단계
 * [번호]는 대시보드 v21부터 붙는 항목 고유 번호. 같은 번호가 앱에 있으면 새로 만들지 않고 그 항목을 고친다.
 * 번호가 없는 예전 QR은 같은 제목·날짜(·시각)로 중복을 가린다.
 */
object QrImport {
    const val MAGIC = "HJQ1"

    data class Part(val batch: String, val index: Int, val total: Int, val body: String)

    data class Event(val title: String, val date: LocalDate, val time: LocalTime?, val endTime: LocalTime?, val location: String, val id: String? = null, val endDate: LocalDate? = null)
    data class Task(val title: String, val date: LocalDate?, val time: LocalTime?, val id: String? = null)
    data class ProjectStep(val title: String, val date: LocalDate?, val done: Boolean, val id: String? = null)
    data class Project(val title: String, val date: LocalDate?, val steps: List<ProjectStep>, val id: String? = null)
    data class Payload(val events: List<Event>, val tasks: List<Task>, val projects: List<Project>) {
        val isEmpty get() = events.isEmpty() && tasks.isEmpty() && projects.isEmpty()
    }

    private val HEADER = Regex("""^$MAGIC ([0-9a-z]+) (\d+)/(\d+)\r?\n""")

    /** QR 한 장 해석. 한줄일정용 QR이 아니면 null */
    fun parsePart(raw: String): Part? {
        val s = raw.removePrefix("﻿")
        val m = HEADER.find(s) ?: return null
        val k = m.groupValues[2].toInt()
        val n = m.groupValues[3].toInt()
        if (n < 1 || k < 1 || k > n) return null
        return Part(m.groupValues[1], k, n, s.substring(m.range.last + 1))
    }

    /** 같은 묶음의 QR을 모은다. 다른 묶음이 들어오면 새로 시작한다. */
    class Collector {
        var batch: String? = null; private set
        var total: Int = 0; private set
        private val parts = sortedMapOf<Int, String>()

        val count get() = parts.size
        val complete get() = total > 0 && parts.size == total
        val missing get() = (1..total).filter { it !in parts }

        /** @return 새 장이면 true, 이미 찍은 장이면 false */
        fun add(p: Part): Boolean {
            if (p.batch != batch || p.total != total) { batch = p.batch; total = p.total; parts.clear() }
            return parts.put(p.index, p.body) == null
        }

        fun text(): String = parts.values.joinToString("\n")
        fun reset() { batch = null; total = 0; parts.clear() }
    }

    fun parse(text: String): Payload {
        val events = ArrayList<Event>()
        val tasks = ArrayList<Task>()
        val projects = ArrayList<Project>()
        var curTitle: String? = null
        var curDate: LocalDate? = null
        var curId: String? = null
        var curSteps = ArrayList<ProjectStep>()
        fun flush() {
            curTitle?.let { projects += Project(it, curDate, curSteps, curId) }
            curTitle = null; curDate = null; curId = null; curSteps = ArrayList()
        }
        for (line in text.split('\n')) {
            val f = line.trimEnd('\r').split('\t')
            fun at(i: Int) = f.getOrNull(i)?.trim().orEmpty()
            fun id(i: Int) = at(i).takeIf { it.isNotEmpty() }
            when (f[0]) {
                "E" -> {
                    val (d, t) = dateTime(at(1)) ?: continue
                    val end = dateTime(at(2))
                    val title = at(3).takeIf { it.isNotEmpty() } ?: continue
                    // 끝이 다른 날이면 여러 날 일정
                    val endDate = end?.first?.takeIf { it.isAfter(d) && it.isBefore(d.plusDays(367)) }
                    events += Event(title, d, t, end?.second, at(4), id(5), endDate)
                }
                "T" -> {
                    val dt = dateTime(at(1))
                    val title = at(2).takeIf { it.isNotEmpty() } ?: continue
                    tasks += Task(title, dt?.first, dt?.second, id(3))
                }
                "P" -> {
                    flush()
                    curTitle = at(2).ifEmpty { null }
                    curDate = dateTime(at(1))?.first
                    curId = id(3)
                }
                "S" -> {
                    if (curTitle == null) continue
                    val title = at(3).takeIf { it.isNotEmpty() } ?: continue
                    curSteps += ProjectStep(title, dateTime(at(1))?.first, at(2) == "1", id(4))
                }
            }
        }
        flush()
        return Payload(events, tasks, projects)
    }

    /** 'YYYY-MM-DD' 또는 'YYYY-MM-DDTHH:mm'. 형식이 틀리면 null */
    private fun dateTime(s: String): Pair<LocalDate, LocalTime?>? {
        if (s.isEmpty()) return null
        return try {
            val d = LocalDate.parse(s.substring(0, 10))
            val t = if (s.length >= 16 && s[10] == 'T') LocalTime.parse(s.substring(11, 16)) else null
            d to t
        } catch (e: Exception) { null }
    }
}
