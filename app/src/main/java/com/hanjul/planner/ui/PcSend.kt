package com.hanjul.planner.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.hanjul.planner.data.Item
import com.hanjul.planner.data.PcExport
import com.hanjul.planner.data.Step
import java.io.File
import java.time.LocalDate

/**
 * 일정을 파일(hanjul-날짜.json)로 만들어 메일 앱으로 보낸다(공유 창).
 * 메일 중계(망연계)에서 첨부가 빠지는 경우를 대비해 본문에도 같은 내용을 BEGIN/END 사이에 넣는다.
 */
object PcSend {
    fun send(context: Context, items: List<Item>, steps: List<Step>, today: LocalDate) {
        val json = PcExport.build(items, steps, today)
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
