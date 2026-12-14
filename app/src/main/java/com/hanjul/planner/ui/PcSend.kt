package com.hanjul.planner.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.hanjul.planner.data.PcExport
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 일정을 파일(hanjul-날짜.json)로 만들어 메일 앱으로 보낸다(공유 창).
 * 메일 중계(망연계)에서 첨부가 빠지는 경우를 대비해 본문에도 같은 내용을 BEGIN/END 사이에 넣는다.
 */
object PcSend {
    fun send(context: Context, parts: List<PcExport.Part>, today: LocalDate) {
        val json = PcExport.assemble(parts)
        val dir = File(context.cacheDir, "export").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, PcExport.fileName(today))
        file.writeText(json, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

        val b64 = android.util.Base64.encodeToString(json.toByteArray(Charsets.UTF_8), android.util.Base64.DEFAULT)
        val body = "한줄일정에서 보낸 일정입니다. 메일 업무 대시보드(v18 이상)가 이 메일을 받으면 자동으로 가져옵니다.\n" +
            "첨부 ${file.name} 는 대시보드 설정 > 데이터 > [폰 일정 가져오기]로 직접 가져와도 됩니다.\n\n" +
            "----- BEGIN HANJUL -----\n" + b64 + "----- END HANJUL -----\n"

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_SUBJECT, "[한줄일정] 일정 보내기 $today")
            putExtra(Intent.EXTRA_TEXT, body)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "PC로 보내기 (메일 앱 선택)"))
    }
}

/** PC로 보낸 기록. 열쇠마다 보낸 내용의 지문을 둔다. */
class PcSentStore(context: Context) {
    private val prefs = context.getSharedPreferences("pc_sent", Context.MODE_PRIVATE)

    fun load(): Map<String, String> =
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).mapNotNull { line ->
            val i = line.lastIndexOf('\t')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()

    val lastAt: String? get() = prefs.getString(AT, null)

    fun save(map: Map<String, String>, at: LocalDateTime = LocalDateTime.now()) {
        prefs.edit()
            .putStringSet(KEY, map.mapTo(HashSet()) { (k, v) -> "$k\t$v" })
            .putString(AT, at.withNano(0).toString())
            .apply()
    }

    fun clear() { prefs.edit().clear().apply() }

    private companion object {
        const val KEY = "map"
        const val AT = "at"
    }
}

/**
 * 보내기 전에 고르는 창. 이미 보낸 그대로인 항목은 기본으로 빼고, "다시 보내기"를 켜면 함께 보낸다.
 * 보낸 뒤에 바뀐 항목은 늘 다시 보낸다.
 */
@Composable
fun PcSendDialog(
    parts: List<PcExport.Part>,
    sent: Map<String, String>,
    lastAt: String?,
    onSend: (List<PcExport.Part>) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
) {
    var resend by remember { mutableStateOf(false) }
    val withStatus = remember(parts, sent) { parts.map { it to PcExport.status(it, sent) } }
    val nNew = withStatus.count { it.second == PcExport.Status.NEW }
    val nChanged = withStatus.count { it.second == PcExport.Status.CHANGED }
    val nSent = withStatus.count { it.second == PcExport.Status.SENT }
    val chosen = withStatus.filter { resend || it.second != PcExport.Status.SENT }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PC로 보내기") },
        text = {
            Column {
                Text("새로 ${nNew}개 · 바뀜 ${nChanged}개 · 이미 보냄 ${nSent}개", style = MaterialTheme.typography.bodyLarge)
                if (nSent > 0) {
                    Row(
                        Modifier.fillMaxWidth().clickable { resend = !resend }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = resend, onCheckedChange = { resend = it },
                            colors = CheckboxDefaults.colors(checkedColor = Pal.Amber, uncheckedColor = Pal.Gray5, checkmarkColor = Pal.Black),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("이미 보낸 ${nSent}개도 다시 보내기", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    if (chosen.isEmpty()) Text("새로 보낼 항목이 없습니다.", style = MaterialTheme.typography.bodySmall, color = Pal.Gray5)
                    chosen.take(MAX_LINES).forEach { (p, st) ->
                        val tag = when (st) {
                            PcExport.Status.NEW -> ""
                            PcExport.Status.CHANGED -> "  [바뀜]"
                            PcExport.Status.SENT -> "  (보냄)"
                        }
                        Text("${p.kind.mark} ${p.label}$tag", style = MaterialTheme.typography.bodySmall,
                            color = if (st == PcExport.Status.CHANGED) Pal.Orange else Pal.Gray6)
                    }
                    if (chosen.size > MAX_LINES) Text("외 ${chosen.size - MAX_LINES}개", style = MaterialTheme.typography.bodySmall, color = Pal.Gray5)
                }
                Spacer(Modifier.padding(top = 6.dp))
                Text(
                    if (sent.isEmpty()) "보낸 뒤에는 기록해 두었다가, 다음부터 이미 보낸 그대로인 항목은 빼고 보냅니다."
                    else "보낸 기록 ${sent.size}개" + (lastAt?.let { " · 마지막 ${it.replace('T', ' ').take(16)}" } ?: "") +
                        ". 빼고 보내도 PC 쪽 일정은 지워지지 않습니다.",
                    style = MaterialTheme.typography.bodySmall, color = Pal.Gray5,
                )
                if (sent.isNotEmpty()) TextButton(onClick = onForget) { Text("보낸 기록 지우기", color = Pal.Gray5) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(chosen.map { it.first }) }, enabled = chosen.isNotEmpty()) { Text("보내기 (${chosen.size}개)") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

private const val MAX_LINES = 30
