package com.hanjul.planner.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.hanjul.planner.data.QrImport

/**
 * 폐쇄망 PC(메일 업무 대시보드 > 폰으로 보내기)의 QR을 차례로 찍는다.
 * 구글 Play 서비스의 QR 스캐너 화면을 쓰므로 카메라 권한이 따로 필요 없다.
 * 여러 장이면 한 장 찍을 때마다 다음 장을 찍도록 스캐너를 다시 연다.
 */
class QrScanFlow(
    private val context: Context,
    private val onMessage: (String) -> Unit,
    private val onComplete: (QrImport.Payload) -> Unit,
) {
    private val collector = QrImport.Collector()

    fun start() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { handle(it.rawValue.orEmpty()) }
            .addOnCanceledListener {
                if (collector.count > 0) onMessage("멈춤 > ${collector.count}/${collector.total}장 읽음. 다시 누르면 이어서 찍습니다.")
            }
            .addOnFailureListener { onMessage("ERR > QR 스캐너를 열 수 없어요: ${it.message}") }
    }

    private fun handle(raw: String) {
        val part = QrImport.parsePart(raw)
        if (part == null) {
            onMessage("ERR > 한줄일정용 QR이 아니에요")
            return
        }
        collector.add(part)
        if (collector.complete) {
            val payload = QrImport.parse(collector.text())
            collector.reset()
            onComplete(payload)
        } else {
            onMessage("OK > ${collector.count}/${collector.total}장 읽음 · 남은 번호: ${collector.missing.joinToString(", ")}")
            start()
        }
    }
}

@Composable
fun QrImportDialog(payload: QrImport.Payload, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PC에서 가져오기") },
        text = {
            Column {
                Text("일정 ${payload.events.size}개 · 할 일 ${payload.tasks.size}개 · 프로젝트 ${payload.projects.size}개",
                    style = MaterialTheme.typography.bodyLarge)
                val names = payload.events.map { "◷ ${it.title}" } + payload.tasks.map { "✓ ${it.title}" } + payload.projects.map { "▤ ${it.title}" }
                Text(names.take(8).joinToString("\n") + if (names.size > 8) "\n외 ${names.size - 8}개" else "",
                    style = MaterialTheme.typography.bodySmall, color = Pal.Gray5)
                Text("이미 있는 항목은 새로 만들지 않고, 회사 PC에서 바뀐 내용이 있으면 고칩니다.", style = MaterialTheme.typography.bodySmall, color = Pal.Gray5)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !payload.isEmpty) { Text("가져오기") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
