package com.zea.howwellsleep.ui

import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zea.howwellsleep.data.SleepLog
import com.zea.howwellsleep.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var exported by remember { mutableStateOf("") }
    val logs = Store.logs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("睡眠日志", onBack)

        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Stat("连续", "${Store.streakDays()} 天")
            Stat("记录", "${logs.size} 次")
            Stat("总时长", "${logs.sumOf { it.activeMs } / 60000} 分")
        }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.weight(1f)) {
                Text("补记", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = {
                    exported = runCatching { exportCsv(ctx, Store.exportCsv()) }
                        .getOrElse { "导出失败：${it.message}" }
                },
                modifier = Modifier.weight(1f)
            ) { Text("导出 CSV", fontSize = 13.sp) }
        }
        if (exported.isNotEmpty()) {
            Text(exported, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.height(12.dp))
        if (logs.isEmpty()) {
            Text(
                "还没有记录。完整跑完一次流程，或结束后手动补记。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.outline
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(logs, key = { it.id }) { log ->
                    LogRow(log, onDelete = {
                        Store.deleteLog(log.id)
                        version++
                    })
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("补记一次") },
            text = {
                Column {
                    Text("用于没用 App 但只要想留个记录的情况", fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（例如：直接睡了 23:10）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val now = System.currentTimeMillis()
                    Store.addLog(
                        SleepLog(
                            id = now,
                            startedAt = now,
                            endedAt = now,
                            activeMs = 0,
                            completed = true,
                            packName = "手动补记",
                            noiseName = "-",
                            intervalMin = 0,
                            manual = true,
                            note = note
                        )
                    )
                    note = ""
                    showAdd = false
                    version++
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun LogRow(log: SleepLog, onDelete: () -> Unit) {
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(fmt.format(Date(log.startedAt)), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                if (log.manual) "补记" else "${log.activeMs / 60000} 分" + if (log.completed) " · 完整" else "",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            "${log.packName} · 底噪 ${log.noiseName}" + if (log.note.isNotEmpty()) " · ${log.note}" else "",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        TextButton(onClick = onDelete) { Text("删除", fontSize = 11.sp) }
    }
}

private fun exportCsv(ctx: android.content.Context, csv: String): String {
    val name = "howwell_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())}.csv"
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "text/csv")
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/好眠")
    }
    val resolver = ctx.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: return "导出失败：无法创建文件"
    resolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
    return "已导出到 下载/好眠/$name"
}
