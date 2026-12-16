package com.hanjul.planner.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** 한 줄 입력을 분석한 결과 */
data class ParsedInput(
    val type: ItemType,
    val title: String,
    val date: LocalDate? = null,
    /** 여러 날 일정의 마지막 날 (하루짜리면 null). "1월4일~6일" -> date 1/4, endDate 1/6 */
    val endDate: LocalDate? = null,
    val time: LocalTime? = null,
    val endTime: LocalTime? = null,
    val repeat: Repeat = Repeat.NONE,
    val repeatDays: Int = 0,
    val steps: List<String> = emptyList(),
    /** steps 와 같은 순서의 단계별 마감일 (없으면 null) */
    val stepDates: List<LocalDate?> = emptyList(),
    val isDeadline: Boolean = false,
)

/**
 * "내일 3시 회의", "금요일까지 보고서", "매주 월요일 9시 팀회의",
 * "이사 준비: 짐 싸기, 업체 예약" 같은 한국어 문장을 분석한다.
 */
object KoreanParser {

    private const val DAY_CHARS = "월화수목금토일"
    private const val SUFFIX = "(?:에는|에|까지|부터|쯤|경|날)?"

    private val eventWords = listOf(
        "회의", "미팅", "약속", "모임", "만남", "생일", "생신", "결혼식", "돌잔치", "장례",
        "진료", "병원", "치과", "검진", "여행", "출장", "수업", "강의", "면접", "행사",
        "예약", "공연", "콘서트", "영화", "식사", "점심", "저녁", "회식", "데이트", "세미나",
        "상담", "레슨", "시험", "발표", "파티", "기념일",
    )

    private val fillerWords = setOf(
        "에", "에는", "까지", "부터", "마감", "은", "는", "날", "쯤", "경", "정도", "까지는", "때",
        "데드라인", "-", "~", ",",
    )

    private const val TIME =
        "(오전|오후|아침|점심|저녁|밤|새벽)?\\s*(\\d{1,2})\\s*(?:시(?!간)\\s*(?:(\\d{1,2})\\s*분|(반)(?=\\s|$|에|쯤|경|까지|부터|~|-))?|:(\\d{2}))"

    private class Work(var text: String) {
        fun take(regex: Regex): MatchResult? {
            val m = regex.find(text) ?: return null
            text = text.removeRange(m.range).let {
                it.substring(0, m.range.first) + " " + it.substring(m.range.first)
            }
            return m
        }
    }

    fun parse(input: String, today: LocalDate = LocalDate.now()): ParsedInput = parseDetail(input, today).parsed

    /** parse 결과 + 여러 일정 나누기에 필요한 정보 */
    private class Detail(
        val parsed: ParsedInput,
        /** 날짜·시간 말고 남은 제목 글자가 있었나 */
        val hasTitle: Boolean,
        /** 글에 날짜(또는 반복)가 직접 적혀 있었나 (시간만 써서 오늘/내일로 채운 건 아님) */
        val hasDate: Boolean,
    )

    /**
     * 여러 일정을 한 번에: 한 줄에 하나씩(줄바꿈) 또는 쉼표로 나눈다.
     *  - "12/16 18:30 병원 치료\n12/19 16:30 병원 치료" -> 2건
     *  - "12/16 18:30, 12/19 16:30 병원 치료" -> 2건 (제목 없는 조각은 제목을 함께 씀)
     *  - 쉼표는 프로젝트 문법(콜론)이 없고, 나눈 조각마다 날짜가 있을 때만 나눈다.
     *    "내일 3시 회의, 강남역" 이나 "매주 월요일, 수요일 운동" 은 그대로 한 건.
     *  - 제목 없는 줄("12/21 18:30")은 같은 줄 뒤쪽 제목, 없으면 바로 앞 일정의 제목을 쓴다.
     * 빈 글이면 빈 목록, 한 건이면 parse 와 같은 결과 하나.
     */
    fun parseMany(input: String, today: LocalDate = LocalDate.now()): List<ParsedInput> {
        val lines = input.split(Regex("\\r?\\n|\\r")).map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        if (lines.size == 1 && splitByComma(lines[0], today) == null) return listOf(parse(lines[0], today))

        // (줄 번호, 조각 글, 분석)
        class Seg(val line: Int, val text: String, val d: Detail)
        val segs = ArrayList<Seg>()
        lines.forEachIndexed { i, line ->
            val pieces = splitByComma(line, today) ?: listOf(line)
            pieces.forEach { segs += Seg(i, it, parseDetail(it, today)) }
        }
        return segs.mapIndexed { i, s ->
            if (s.d.hasTitle) return@mapIndexed s.d.parsed
            val donor = segs.drop(i + 1).firstOrNull { it.line == s.line && it.d.hasTitle }
                ?: segs.take(i).lastOrNull { it.d.hasTitle }
                ?: segs.drop(i + 1).firstOrNull { it.d.hasTitle }
            if (donor == null) s.d.parsed else parse(s.text + " " + donor.d.parsed.title, today)
        }
    }

    /** 쉼표로 여러 일정이면 조각들, 아니면 null */
    private fun splitByComma(line: String, today: LocalDate): List<String>? {
        if (projectColon.find(line) != null) return null
        val pieces = line.split(Regex("[,，、]")).map { it.trim() }.filter { it.isNotEmpty() }
        if (pieces.size < 2) return null
        if (parse(line, today).repeat != Repeat.NONE) return null
        val ds = pieces.map { parseDetail(it, today) }
        if (ds.any { !it.hasDate || it.parsed.repeat != Repeat.NONE }) return null
        return pieces
    }

    /** "제목: 단계1, 단계2" 의 콜론 (숫자 사이 콜론 3:30 은 제외) */
    private val projectColon = Regex("(?<!\\d)[:：]|[:：](?!\\d)")

    private fun parseDetail(input: String, today: LocalDate): Detail {
        val original = input.trim()
        if (original.isEmpty()) return Detail(ParsedInput(ItemType.TASK, ""), hasTitle = false, hasDate = false)

        var head = original
        var steps = emptyList<String>()
        var forceProject = false

        // 1) 프로젝트: "제목: 단계1, 단계2" (숫자 사이 콜론 3:30 은 제외)
        val colon = projectColon.find(original)
        if (colon != null) {
            val tail = original.substring(colon.range.last + 1)
            val parts = tail.split(Regex("[,，、;]|(?<!\\d)/|/(?!\\d)|\\s+그리고\\s+|→|>"))
                .map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isNotEmpty()) {
                steps = parts
                head = original.substring(0, colon.range.first)
            }
        }
        val w = Work(" $head ")
        if (w.take(Regex("\\s프로젝트\\s|^\\s*프로젝트|프로젝트\\s*$")) != null) forceProject = true

        var date: LocalDate? = null
        var time: LocalTime? = null
        var endTime: LocalTime? = null
        var repeat = Repeat.NONE
        var repeatDays = 0
        var deadline = false

        fun noteSuffix(m: MatchResult) {
            if (m.value.trimEnd().endsWith("까지")) deadline = true
        }

        // 2) 반복
        w.take(Regex("매일$SUFFIX|날마다"))?.let { repeat = Repeat.DAILY }
        if (repeat == Repeat.NONE) {
            w.take(Regex("(?:매\\s*)?(?:평일|주중)(?:마다)?"))?.let { repeat = Repeat.WEEKDAYS }
        }
        if (repeat == Repeat.NONE) {
            w.take(Regex("매\\s*주말|주말마다"))?.let {
                repeat = Repeat.WEEKLY
                repeatDays = DayMask.of(listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
            }
        }
        if (repeat == Repeat.NONE) {
            val dayList = "[$DAY_CHARS](?:요일|욜)(?:\\s*[,·와과및/]?\\s*[$DAY_CHARS](?:요일|욜))*"
            val m = w.take(Regex("매\\s*주\\s*($dayList)?\\s*(?:마다)?$SUFFIX"))
                ?: w.take(Regex("($dayList)마다"))
            if (m != null) {
                repeat = Repeat.WEEKLY
                val days = m.groupValues[1]
                repeatDays = DayMask.of(weekdayChars(days))
            }
        }
        if (repeat == Repeat.NONE) {
            val m = w.take(Regex("(?:매\\s*달|매\\s*월|달마다)\\s*(?:(\\d{1,2})\\s*일)?$SUFFIX"))
            if (m != null) {
                repeat = Repeat.MONTHLY
                val day = m.groupValues[1].toIntOrNull()
                if (day != null && day in 1..31) {
                    date = monthDay(today.year, today.monthValue, day).let {
                        if (it.isBefore(today)) monthDay(today.plusMonths(1).year, today.plusMonths(1).monthValue, day) else it
                    }
                }
            }
        }
        if (repeat == Repeat.NONE) {
            val m = w.take(Regex("(?:매\\s*년|해마다)\\s*(?:(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일)?$SUFFIX"))
            if (m != null) {
                repeat = Repeat.YEARLY
                val mo = m.groupValues[1].toIntOrNull()
                val d = m.groupValues[2].toIntOrNull()
                if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                    date = monthDay(today.year, mo, d).let { if (it.isBefore(today)) monthDay(today.year + 1, mo, d) else it }
                }
            }
        }

        // 3) 시간 (범위 먼저)
        val range = w.take(Regex("$TIME\\s*(?:~|-|부터)\\s*$TIME\\s*(?:까지)?"))
        if (range != null) {
            val g = range.groupValues
            val start = toTime(g[1], g[2], g[3], g[4], g[5], null)
            if (start != null) {
                time = start
                endTime = toTime(g[6], g[7], g[8], g[9], g[10], start)
            }
        } else {
            val m = w.take(Regex("$TIME$SUFFIX"))
            if (m != null) {
                val g = m.groupValues
                time = toTime(g[1], g[2], g[3], g[4], g[5], null)
                if (time != null) noteSuffix(m)
            } else {
                w.take(Regex("정오$SUFFIX"))?.let { time = LocalTime.NOON; noteSuffix(it) }
                    ?: w.take(Regex("자정$SUFFIX"))?.let { time = LocalTime.MIDNIGHT; noteSuffix(it) }
            }
        }

        // 4) 날짜 (기간 먼저: "1월4일~6일", "4일부터 6일까지", "이번주 월~수" ...)
        var endDate: LocalDate? = null
        if (date == null && repeat == Repeat.NONE) {
            takeDateRange(w, today)?.let { (s, e) -> date = s; endDate = e }
        }
        if (date == null) date = takeDate(w, today) { deadline = true }
        // "1월4일부터 3일간", "1월4일 2박3일"
        if (date != null && endDate == null && repeat == Repeat.NONE) {
            w.take(Regex("(?:부터)?\\s*(\\d{1,2})\\s*일\\s*(?:간|동안)|(\\d{1,2})\\s*박\\s*(\\d{1,2})\\s*일"))?.let {
                val n = (it.groupValues[1].ifEmpty { it.groupValues[3] }).toInt()
                if (n in 2..MAX_SPAN) endDate = date!!.plusDays(n - 1L)
            }
        }

        // 반복인데 날짜가 없으면 오늘 이후 첫 날짜
        if (repeat != Repeat.NONE) {
            val start = date ?: today
            date = Recurrence.nextOnOrAfter(start, repeat, repeatDays, start) ?: start
        }

        // 5) 마감 표현
        if (w.take(Regex("까지|마감|데드라인")) != null) deadline = true

        // 6) 제목 정리
        var title = w.text.split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in fillerWords }
            .joinToString(" ")
            .trim(' ', ',', '.', '-', '~', '!')
        val hasTitle = title.isNotEmpty()
        if (title.isEmpty()) title = if (head.isNotBlank()) head.trim() else original

        val type = when {
            steps.isNotEmpty() || forceProject -> ItemType.PROJECT
            endDate != null -> ItemType.EVENT
            deadline -> ItemType.TASK
            time != null -> ItemType.EVENT
            eventWords.any { title.contains(it) } && date != null -> ItemType.EVENT
            else -> ItemType.TASK
        }

        // 단계별 마감일: "짐 싸기 12/1" -> 제목 "짐 싸기", 마감 12월 1일
        val stepParsed = steps.map { part ->
            val sp = parse(part, today)
            if (sp.date != null && sp.title.isNotBlank()) sp.title to sp.date else part to null
        }
        steps = stepParsed.map { it.first }
        val stepDates = stepParsed.map { it.second }
        if (type == ItemType.PROJECT && date == null) date = stepDates.filterNotNull().maxOrNull()

        val hasDate = date != null
        // 날짜 없이 시간만 쓰면: 이미 지난 시간이면 내일, 아니면 오늘
        if (date == null && time != null) {
            date = if (time!!.isBefore(LocalTime.now()) && today == LocalDate.now()) today.plusDays(1) else today
        }

        return Detail(ParsedInput(
            type = type,
            title = title,
            date = date,
            endDate = endDate,
            time = time,
            endTime = endTime,
            repeat = repeat,
            repeatDays = repeatDays,
            steps = steps,
            stepDates = stepDates,
            isDeadline = deadline && endDate == null,
        ), hasTitle = hasTitle, hasDate = hasDate)
    }

    private fun weekdayChars(s: String): List<DayOfWeek> {
        // "월요일, 수요일" -> [MON, WED]; "요일"의 '일'은 일요일이 아님
        val cleaned = s.replace("요일", "").replace("욜", "")
        return cleaned.filter { it in DAY_CHARS }.map { dayOf(it) }.distinct()
    }

    private fun dayOf(c: Char): DayOfWeek = when (c) {
        '월' -> DayOfWeek.MONDAY
        '화' -> DayOfWeek.TUESDAY
        '수' -> DayOfWeek.WEDNESDAY
        '목' -> DayOfWeek.THURSDAY
        '금' -> DayOfWeek.FRIDAY
        '토' -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }

    private fun monthDay(year: Int, month: Int, day: Int): LocalDate {
        val first = LocalDate.of(year, month, 1)
        return first.withDayOfMonth(minOf(day, first.lengthOfMonth()))
    }

    private fun toTime(
        marker: String, hourS: String, minS: String, half: String, colonMin: String,
        startForEnd: LocalTime?,
    ): LocalTime? {
        var h = hourS.toIntOrNull() ?: return null
        val min = when {
            colonMin.isNotEmpty() -> colonMin.toInt()
            half.isNotEmpty() -> 30
            minS.isNotEmpty() -> minS.toInt()
            else -> 0
        }
        if (h > 24 || min > 59) return null
        if (h == 24) h = 0
        when (marker) {
            "오전", "아침", "새벽" -> if (h == 12) h = 0
            "오후", "저녁", "밤" -> if (h < 12) h += 12
            "점심" -> if (h in 1..4) h += 12
            else -> {
                if (startForEnd != null) {
                    // 끝 시간: 시작보다 앞이면 오후로
                    if (h < 12 && h < startForEnd.hour && h + 12 > startForEnd.hour) h += 12
                } else if (colonMin.isEmpty() || h < 7) {
                    // "3시" -> 오후 3시, "7시"~"11시" -> 오전, "12시" -> 낮 12시
                    if (h in 1..6) h += 12
                }
            }
        }
        if (h > 23) return null
        return LocalTime.of(h, min)
    }

    /** 기간 일정 최대 길이(일) */
    const val MAX_SPAN = 366

    private const val RANGE_SEP = "\\s*(?:~|〜|∼|-|–|—|부터|에서)\\s*"
    private const val RANGE_END = "\\s*(?:까지(?:는)?|동안|사이)?"

    /**
     * 여러 날 일정의 기간. 찾으면 (첫날, 마지막 날).
     *  - 1월4일~6일, 1월4-6일, 1월 4일에서 6일, 1월4일부터 1월6일까지, 12월30일~1월2일(해 넘김)
     *  - 1/4~1/6, 1/4-6, 1.4~1.6, 2027.1.4~2027.1.6, 2027-01-04~2027-01-06
     *  - 4~6일, 4일~6일, 4일부터 6일까지 (이번 달, 이미 지났으면 다음 달)
     *  - 월~수, 월요일부터 수요일까지, 이번주 월~수, 다음주 화-목
     */
    private fun takeDateRange(w: Work, today: LocalDate): Pair<LocalDate, LocalDate>? {
        fun ok(s: LocalDate, e: LocalDate) = !e.isBefore(s) && e != s && java.time.temporal.ChronoUnit.DAYS.between(s, e) < MAX_SPAN

        fun ymd(y: Int, m: Int, d: Int): LocalDate? =
            if (m in 1..12 && d in 1..31) monthDay(y, m, d) else null

        // 연-월-일 (ISO)
        val iso = Regex("(?<![\\d.])(\\d{4})-(\\d{1,2})-(\\d{1,2})\\s*(?:~|〜|∼|부터|에서)\\s*(?:(\\d{4})-)?(?:(\\d{1,2})-)?(\\d{1,2})(?![\\d:])$RANGE_END")
        // [연] 월 일 ~ [[연] 월] 일
        val md = Regex(
            "(?<![\\d.:/])(?:(\\d{4})\\s*[.년/]\\s*)?(\\d{1,2})\\s*(?:월|[./])\\s*(\\d{1,2})\\s*(?:일)?" + RANGE_SEP +
                "(?:(\\d{4})\\s*[.년/]\\s*)?(?:(\\d{1,2})\\s*(?:월|[./])\\s*)?(\\d{1,2})(?:\\s*일)?+(?![\\d:.시분%배간])(?!\\s*(?:간|동안|박))$RANGE_END"
        )
        for (re in listOf(iso, md)) {
            val m = re.find(w.text) ?: continue
            val g = m.groupValues
            val y1 = g[1].toIntOrNull()
            val m1 = g[2].toInt(); val d1 = g[3].toInt()
            val m2 = g[5].toIntOrNull() ?: m1; val d2 = g[6].toInt()
            var s = ymd(y1 ?: today.year, m1, d1) ?: continue
            var e = ymd(g[4].toIntOrNull() ?: s.year, m2, d2) ?: continue
            if (e.isBefore(s) && g[4].isEmpty()) {
                // 12월30일~1월2일 -> 해 넘김, 1월30일~2일 -> 달 넘김
                e = if (g[5].isEmpty()) e.plusMonths(1).let { monthDay(it.year, it.monthValue, d2) } else e.plusYears(1)
            }
            if (y1 == null && e.isBefore(today)) { s = s.plusYears(1); e = e.plusYears(1) }
            if (!ok(s, e)) continue
            w.take(re); return s to e
        }

        // 일 ~ 일 (이번 달)
        val dd = Regex("(?<![\\d.:/월])(\\d{1,2})\\s*(?:일)?$RANGE_SEP(\\d{1,2})\\s*일(?![\\d간])(?!\\s*동안)$RANGE_END")
        dd.find(w.text)?.let { m ->
            val d1 = m.groupValues[1].toInt(); val d2 = m.groupValues[2].toInt()
            if (d1 in 1..31 && d2 in 1..31) {
                var base = today.withDayOfMonth(1)
                fun build(b: LocalDate): Pair<LocalDate, LocalDate> {
                    val s = monthDay(b.year, b.monthValue, d1)
                    val e = if (d2 >= d1) monthDay(b.year, b.monthValue, d2)
                    else b.plusMonths(1).let { monthDay(it.year, it.monthValue, d2) }
                    return s to e
                }
                var r = build(base)
                if (r.second.isBefore(today)) { base = base.plusMonths(1); r = build(base) }
                if (ok(r.first, r.second)) { w.take(dd); return r }
            }
        }

        // 요일 ~ 요일
        val dayC = "[$DAY_CHARS]"
        val wd = Regex(
            "(?:(이번|다음|다다음)\\s*주\\s*)?(?<![가-힣&&[^주]])($dayC)(?:요일|욜)?$RANGE_SEP($dayC)(?:요일|욜)?(?=$|\\s|[,.!]|까지|에|동안|사이)$RANGE_END"
        )
        wd.find(w.text)?.let { m ->
            val sd = dayOf(m.groupValues[2][0]); val ed = dayOf(m.groupValues[3][0])
            if (sd != ed) {
                val s = when (val p = m.groupValues[1]) {
                    "" -> today.with(TemporalAdjusters.nextOrSame(sd))
                    else -> {
                        val weeks = when (p) { "다음" -> 1L; "다다음" -> 2L; else -> 0L }
                        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(weeks).plusDays(sd.value - 1L)
                    }
                }
                val e = s.with(TemporalAdjusters.nextOrSame(ed))
                w.take(wd); return s to e
            }
        }
        return null
    }

    private fun takeDate(w: Work, today: LocalDate, onDeadline: () -> Unit): LocalDate? {
        fun hit(m: MatchResult) { if (m.value.trimEnd().endsWith("까지")) onDeadline() }
        val daysRe = "([$DAY_CHARS])(?:요일|욜)"

        w.take(Regex("내일\\s*모레$SUFFIX|모레$SUFFIX"))?.let { hit(it); return today.plusDays(2) }
        w.take(Regex("오늘$SUFFIX"))?.let { hit(it); return today }
        w.take(Regex("내일$SUFFIX"))?.let { hit(it); return today.plusDays(1) }
        w.take(Regex("글피$SUFFIX"))?.let { hit(it); return today.plusDays(3) }

        w.take(Regex("(\\d{1,3})\\s*일\\s*(?:뒤|후)$SUFFIX"))?.let {
            hit(it); return today.plusDays(it.groupValues[1].toLong())
        }
        w.take(Regex("(\\d{1,2})\\s*주\\s*(?:뒤|후)$SUFFIX"))?.let {
            hit(it); return today.plusWeeks(it.groupValues[1].toLong())
        }
        w.take(Regex("(\\d{1,2})\\s*(?:개월|달)\\s*(?:뒤|후)$SUFFIX"))?.let {
            hit(it); return today.plusMonths(it.groupValues[1].toLong())
        }

        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        w.take(Regex("(다음|다다음|이번)\\s*주\\s*$daysRe$SUFFIX"))?.let {
            hit(it)
            val weeks = when (it.groupValues[1]) { "다음" -> 1L; "다다음" -> 2L; else -> 0L }
            return monday.plusWeeks(weeks).plusDays((dayOf(it.groupValues[2][0]).value - 1).toLong())
        }
        w.take(Regex("(다음|이번)\\s*주\\s*말$SUFFIX|주말$SUFFIX"))?.let {
            hit(it)
            val sat = monday.plusDays(5)
            return if (it.groupValues[1] == "다음") sat.plusWeeks(1) else sat
        }
        w.take(Regex("다음\\s*주$SUFFIX"))?.let { hit(it); return monday.plusWeeks(1) }

        w.take(Regex("다음\\s*달\\s*(\\d{1,2})\\s*일$SUFFIX"))?.let {
            hit(it)
            val nm = today.plusMonths(1)
            return monthDay(nm.year, nm.monthValue, it.groupValues[1].toInt().coerceIn(1, 31))
        }
        w.take(Regex("다음\\s*달\\s*(?:말|끝)$SUFFIX"))?.let {
            hit(it); return today.plusMonths(1).with(TemporalAdjusters.lastDayOfMonth())
        }
        w.take(Regex("이번\\s*달\\s*(?:말|안|끝)$SUFFIX|월말$SUFFIX"))?.let {
            hit(it); return today.with(TemporalAdjusters.lastDayOfMonth())
        }
        w.take(Regex("다음\\s*달$SUFFIX"))?.let { hit(it); return today.plusMonths(1).withDayOfMonth(1) }

        w.take(Regex("(\\d{4})\\s*[.\\-/년]\\s*(\\d{1,2})\\s*[.\\-/월]\\s*(\\d{1,2})\\s*일?$SUFFIX"))?.let {
            hit(it)
            val (y, mo, d) = it.destructured
            if (mo.toInt() in 1..12) return monthDay(y.toInt(), mo.toInt(), d.toInt().coerceIn(1, 31))
        }
        w.take(Regex("(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일$SUFFIX"))?.let {
            hit(it)
            val mo = it.groupValues[1].toInt()
            val d = it.groupValues[2].toInt().coerceIn(1, 31)
            if (mo in 1..12) {
                val c = monthDay(today.year, mo, d)
                return if (c.isBefore(today)) monthDay(today.year + 1, mo, d) else c
            }
        }
        w.take(Regex("(?<![\\d:])(\\d{1,2})/(\\d{1,2})(?![\\d:])$SUFFIX"))?.let {
            hit(it)
            val mo = it.groupValues[1].toInt()
            val d = it.groupValues[2].toInt().coerceIn(1, 31)
            if (mo in 1..12) {
                val c = monthDay(today.year, mo, d)
                return if (c.isBefore(today)) monthDay(today.year + 1, mo, d) else c
            }
        }
        w.take(Regex("(?<!\\d)(?<!박)(?<!박 )(\\d{1,2})\\s*일(?![\\d간])(?!\\s*동안)$SUFFIX"))?.let {
            hit(it)
            val d = it.groupValues[1].toInt()
            if (d in 1..31) {
                val c = monthDay(today.year, today.monthValue, d)
                return if (c.isBefore(today)) {
                    val nm = today.plusMonths(1); monthDay(nm.year, nm.monthValue, d)
                } else c
            }
        }
        w.take(Regex("$daysRe$SUFFIX"))?.let {
            hit(it)
            return today.with(TemporalAdjusters.nextOrSame(dayOf(it.groupValues[1][0])))
        }
        return null
    }
}
