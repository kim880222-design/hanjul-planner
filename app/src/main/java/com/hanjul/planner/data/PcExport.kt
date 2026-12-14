package com.hanjul.planner.data

import com.hanjul.planner.domain.ItemType
import com.hanjul.planner.domain.Recurrence
import com.hanjul.planner.domain.Repeat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 폐쇄망 PC의 메일 업무 대시보드로 보낼 파일(JSON)을 만든다. (QR 가져오기의 반대 방향)
 * 대시보드에는 반복 기능이 없어서, 반복 일정은 날짜별로 하나씩 펼쳐서 넣는다.
 * 같은 항목은 늘 같은 id("hj-...")를 가지므로, 여러 번 보내도 대시보드에서 중복되지 않고 갱신된다.
 * 대시보드에서 QR로 가져온 항목(extId 있음)은 대시보드의 원래 id로 보내, 대시보드의 그 항목이 고쳐지게 한다.
 */
object PcExport {
    const val FORMAT = "hanjul-planner-export"

    /** 반복 일정을 펼칠 범위: 오늘 기준 앞뒤 */
    const val PAST_DAYS = 30L
    const val FUTURE_DAYS = 180L

    private val DAY = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun fileName(today: LocalDate) = "hanjul-${today.format(DAY)}.json"

    /** 보내는 단위 하나: 할 일 하나, 일정 하나(반복은 날짜별), 프로젝트 하나(단계 포함) */
    enum class Kind(val mark: String) { TODO("✓"), EVENT("◷"), PROJECT("▤") }

    /**
     * @param key 보낸 기록에서 쓰는 열쇠 ("t:id", "e:id", "p:id")
     * @param json 대시보드로 가는 내용 그대로. 이것이 달라지면 "바뀜"으로 본다.
     */
    data class Part(val kind: Kind, val key: String, val label: String, val json: String) {
        val fingerprint: String get() = fingerprintOf(json)
    }

    /** 이전에 보낸 것과 비교한 상태 */
    enum class Status { NEW, CHANGED, SENT }

    fun build(items: List<Item>, steps: List<Step>, today: LocalDate, now: LocalDateTime = LocalDateTime.now()): String =
        assemble(parts(items, steps, today), now)

    fun parts(items: List<Item>, steps: List<Step>, today: LocalDate): List<Part> {
        val from = today.minusDays(PAST_DAYS)
        val to = today.plusDays(FUTURE_DAYS)
        val out = ArrayList<Part>()

        for (it in items) when (it.type) {
            ItemType.TASK -> {
                // 반복 할 일은 오늘 이후 첫 날짜 하나만 마감으로 넣는다
                val due = if (it.repeat != Repeat.NONE && it.date != null)
                    Recurrence.nextOnOrAfter(it.date, it.repeat, it.repeatDays, today) ?: it.date
                else it.date
                val id = it.extId ?: "hj-${it.id}"
                out += Part(Kind.TODO, "t:$id", it.title, obj(
                    "id" to str(id),
                    "title" to str(it.title),
                    "due" to dt(due, it.time),
                    "done" to it.done.toString(),
                    "memo" to str(memo(it)),
                ))
            }
            ItemType.EVENT -> {
                val d = it.date ?: continue
                val dates = if (it.repeat == Repeat.NONE) listOf(d)
                else Recurrence.occurrencesBetween(d, it.repeat, it.repeatDays, from, to)
                val span = Agenda.spanDays(it)
                for (day in dates) {
                    val id = if (it.repeat == Repeat.NONE) it.extId ?: "hj-${it.id}" else "hj-${it.id}-${day.format(DAY)}"
                    val label = if (it.repeat == Repeat.NONE) it.title else "${it.title} (${day.monthValue}/${day.dayOfMonth})"
                    out += Part(Kind.EVENT, "e:$id", label, obj(
                        "id" to str(id),
                        "title" to str(it.title),
                        "start" to dt(day, it.time),
                        // 여러 날 일정은 끝을 마지막 날로
                        "end" to (if (it.endTime != null || span > 0) dt(day.plusDays(span), it.endTime) else "null"),
                        "location" to str(it.location),
                        "done" to (it.repeat == Repeat.NONE && it.done).toString(),
                        "memo" to str(memo(it)),
                    ))
                }
            }
            ItemType.PROJECT -> {
                val ps = steps.filter { s -> s.projectId == it.id }.sortedBy { s -> s.position }
                val id = it.extId ?: "hj-${it.id}"
                out += Part(Kind.PROJECT, "p:$id", it.title, obj(
                    "id" to str(id),
                    "name" to str(it.title),
                    "status" to str(if (it.done) "done" else "active"),
                    "due" to dt(it.date, null),
                    "memo" to str(memo(it)),
                    "steps" to ps.joinToString(",", "[", "]") { s ->
                        obj(
                            "id" to str(s.extId ?: "hj-s${s.id}"),
                            "title" to str(s.title),
                            "due" to dt(s.date, null),
                            "done" to s.done.toString(),
                        )
                    },
                ))
            }
        }
        return out
    }

    fun assemble(parts: List<Part>, now: LocalDateTime = LocalDateTime.now()): String {
        fun list(k: Kind) = parts.filter { it.kind == k }.joinToString(",\n", "[\n", "\n]") { it.json }
        return "{\n" +
            "\"format\":" + str(FORMAT) + ",\n" +
            "\"version\":1,\n" +
            "\"exportedAt\":" + str(now.withNano(0).toString()) + ",\n" +
            "\"todos\":" + list(Kind.TODO) + ",\n" +
            "\"events\":" + list(Kind.EVENT) + ",\n" +
            "\"projects\":" + list(Kind.PROJECT) + "\n}\n"
    }

    // ------------------------------------------------------------ 보낸 기록
    // 대시보드는 받은 파일에 없는 항목을 지우지 않으므로, 이미 보낸 그대로인 항목은 빼고 보내도 된다.

    /** sent: 보낸 기록 { 열쇠: 보낸 내용의 지문 } */
    fun status(p: Part, sent: Map<String, String>): Status = when (sent[p.key]) {
        null -> Status.NEW
        p.fingerprint -> Status.SENT
        else -> Status.CHANGED
    }

    /**
     * 보낸 뒤의 새 기록. 지금 앱에 없는 열쇠(지운 항목, 범위를 벗어난 반복 날짜)는 정리하고,
     * 이번에 보낸 것은 지금 내용으로 적는다. 이번에 뺀 것은 예전 기록을 그대로 둔다.
     */
    fun recordAfterSend(all: List<Part>, sentNow: List<Part>, old: Map<String, String>): Map<String, String> {
        val keys = all.mapTo(HashSet()) { it.key }
        val m = old.filterKeys { it in keys }.toMutableMap()
        for (p in sentNow) m[p.key] = p.fingerprint
        return m
    }

    fun fingerprintOf(s: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(16)

    private fun memo(it: Item): String {
        val r = Recurrence.describe(it.repeat, it.repeatDays, it.date)
        return listOf(it.note.trim(), if (r.isNotEmpty()) "반복: $r" else "")
            .filter { s -> s.isNotEmpty() }.joinToString("\n")
    }

    /** 대시보드 형식: 'YYYY-MM-DD' 또는 'YYYY-MM-DDTHH:mm' */
    private fun dt(d: LocalDate?, t: LocalTime?): String = when {
        d == null -> "null"
        t == null -> str(d.toString())
        else -> str("%sT%02d:%02d".format(d.toString(), t.hour, t.minute))
    }

    private fun obj(vararg kv: Pair<String, String>) =
        kv.joinToString(",", "{", "}") { (k, v) -> str(k) + ":" + v }

    fun str(s: String): String {
        val b = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> b.append("\\\"")
            c == '\\' -> b.append("\\\\")
            c == '\n' -> b.append("\\n")
            c == '\r' -> b.append("\\r")
            c == '\t' -> b.append("\\t")
            c < ' ' || c == ' ' || c == ' ' -> b.append("\\u%04x".format(c.code))
            else -> b.append(c)
        }
        return b.append('"').toString()
    }
}
