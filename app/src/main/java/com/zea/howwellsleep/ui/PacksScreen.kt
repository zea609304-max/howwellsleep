package com.zea.howwellsleep.ui

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zea.howwellsleep.data.Bookmark
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.SoundPack
import com.zea.howwellsleep.data.Store
import com.zea.howwellsleep.player.Engine

@Composable
fun PacksScreen(
    config: SessionConfig,
    onConfigChange: (SessionConfig) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    var candidates by remember { mutableStateOf<List<Triple<String, Uri, Long>>>(emptyList()) }
    var showPicker by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SoundPack?>(null) }

    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                runCatching {
                    ctx.contentResolver.takePersistableUriPermission(
                        tree, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                candidates = scanAudio(ctx, tree)
                if (candidates.isEmpty()) {
                    showPicker = true
                } else {
                    showPicker = true
                }
            }
        }

    val packs = Store.packs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("自定义引导音频", onBack)
        Text(
            "导入自己的整段引导音频，导入后自动识别时长；书签可选，用来在段落之间留一点停顿",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(10.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(packs, key = { it.id }) { p ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onConfigChange(config.copy(packId = p.id))
                            Store.upsertPack(p.copy(isDefault = true))
                            version++
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = config.packId == p.id,
                        onClick = {
                            onConfigChange(config.copy(packId = p.id))
                            Store.upsertPack(p.copy(isDefault = true))
                            version++
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.name, fontSize = 16.sp)
                        Text(
                            "${fmtTime(p.durationMs)} · ${p.bookmarks.size} 个书签" +
                                if (p.isBuiltin) " · 内置" else "",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    TextButton(onClick = { editing = p }) { Text("书签", fontSize = 12.sp) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }

        Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
            Text("导入声音包（选文件夹）")
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "不会复制文件，只记住位置。支持 mp3 / wav / m4a / ogg / flac。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(if (candidates.isEmpty()) "没找到音频" else "选择要导入的音频") },
            text = {
                if (candidates.isEmpty()) {
                    Text("这个文件夹里没有可用的音频文件，换一个再试。", fontSize = 13.sp)
                } else {
                    Column {
                        candidates.forEach { (name, uri, dur) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val pack = SoundPack(
                                            id = "user_" + System.currentTimeMillis(),
                                            name = name.substringBeforeLast('.'),
                                            source = "uri:$uri",
                                            durationMs = dur,
                                            isDefault = false,
                                            isBuiltin = false
                                        )
                                        Store.upsertPack(pack)
                                        onConfigChange(config.copy(packId = pack.id))
                                        showPicker = false
                                        version++
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(fmtTime(dur), fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) { Text("关闭") }
            }
        )
    }

    editing?.let { pack ->
        BookmarkDialog(
            pack = pack,
            onDismiss = { editing = null },
            onSave = {
                Store.updateBookmarks(pack.id, it)
                editing = null
                version++
            }
        )
    }
}

@Composable
private fun BookmarkDialog(
    pack: SoundPack,
    onDismiss: () -> Unit,
    onSave: (List<Bookmark>) -> Unit
) {
    var list by remember { mutableStateOf(pack.bookmarks) }
    val playingThis = Engine.activePack?.id == pack.id

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("书签 · ${pack.name}", fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "书签位置会停顿（只用底噪）：模板的逐句停顿 + 这里的额外静默。额外静默 0 秒时仍按模板停顿；整段音频不会重播。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline
                )
                Spacer(Modifier.height(10.dp))
                Column(modifier = Modifier.height(240.dp)) {
                    LazyColumn {
                        items(list) { b ->
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${fmtTime(b.positionMs)}  ${b.label}",
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        "${b.silenceMs / 1000} 秒",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = (b.silenceMs / 1000f).coerceIn(0f, 30f),
                                    onValueChange = { v ->
                                        list = list.map {
                                            if (it === b) it.copy(silenceMs = (v * 1000).toLong()) else it
                                        }
                                    },
                                    valueRange = 0f..30f,
                                    steps = 29
                                )
                            }
                        }
                    }
                }
                if (playingThis) {
                    OutlinedButton(
                        onClick = {
                            val pos = Engine.currentPositionMs
                            list = list + Bookmark(
                                positionMs = pos,
                                silenceMs = 8000,
                                label = "新书签 ${fmtTime(pos)}"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("在当前位置（${fmtTime(Engine.currentPositionMs)}）加一个") }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(list) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun scanAudio(ctx: android.content.Context, tree: Uri): List<Triple<String, Uri, Long>> {
    val out = ArrayList<Triple<String, Uri, Long>>()
    runCatching {
        val docId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cursor = ctx.contentResolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )
        cursor?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val id = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                val lower = name.lowercase()
                val isAudio = mime.startsWith("audio/") ||
                    lower.endsWith(".mp3") || lower.endsWith(".wav") ||
                    lower.endsWith(".m4a") || lower.endsWith(".ogg") ||
                    lower.endsWith(".flac") || lower.endsWith(".aac")
                if (!isAudio) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                val dur = runCatching {
                    MediaMetadataRetriever().use { mmr ->
                        mmr.setDataSource(ctx, uri)
                        (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "0")
                            .toLong()
                    }
                }.getOrDefault(0L)
                out.add(Triple(name, uri, dur))
            }
        }
    }
    return out
}
