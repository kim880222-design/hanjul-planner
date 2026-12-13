package com.hanjul.planner.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hanjul.planner.data.Agenda
import com.hanjul.planner.data.Item
import com.hanjul.planner.domain.DayMask
import com.hanjul.planner.domain.KoreanDate
import com.hanjul.planner.domain.Repeat
import java.time.LocalDate

/** 일정 정보 보기 창: 내용을 먼저 보여 주고, [편집]을 누르면 고치기 창으로 간다 */
@Composable
fun EventInfoDialog(
    item: Item,
    date: LocalDate?,
    today: LocalDate,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val day = date ?: item.date
    val time = when {
        item.time == null -> "하루 종일"
        item.endTime != null -> "${KoreanDate.time(item.time)} ~ ${KoreanDate.time(item.endTime)}"
        else -> KoreanDate.time(item.time)
    }
    val repeat = when (item.repeat) {
        Repeat.NONE -> null
        Repeat.WEEKLY -> DayMask.days(item.repeatDays).joinToString("·") { KoreanDate.dayShort(it) }
            .let { if (it.isEmpty()) "매주" else "매주 $it" }
        else -> item.repeat.label
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.title, color = EventColor, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val span = Agenda.spanDays(item)
                if (span > 0 && item.date != null) {
                    val k = date?.let { Agenda.dayIndex(item, it) }
                    val first = if (date != null && k != null) date.minusDays(k - 1L) else item.date
                    InfoLine("기간", KoreanDate.range(first, first.plusDays(span), today) + " (${span + 1}일)")
                    if (k != null) InfoLine("이날", "${k}일째")
                } else day?.let { InfoLine("날짜", KoreanDate.date(it, today)) }
                InfoLine("시간", time)
                if (item.location.isNotBlank()) InfoLine("장소", item.location)
                repeat?.let { InfoLine("반복", it) }
                InfoLine("알림", KoreanDate.reminder(item.remindBefore))
                if (item.note.isNotBlank()) InfoLine("메모", item.note)
            }
        },
        confirmButton = { TextButton(onClick = onEdit) { Text("편집") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Pal.Gray5, modifier = Modifier.width(48.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Pal.Text)
    }
}
