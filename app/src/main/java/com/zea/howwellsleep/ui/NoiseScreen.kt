package com.zea.howwellsleep.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zea.howwellsleep.data.NoiseTrack
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.Store

/** 自定义底噪：只管导入与删除；选哪条底噪在「声音设置」里 */
@Composable
fun NoiseScreen(
    config: SessionConfig,
    onChange: (SessionConfig) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "自定义底噪"
            Store.addNoise(
                NoiseTrack(
                    id = "user_noise_" + System.currentTimeMillis(),
                    name = name.take(20),
                    source = "uri:$uri",
                    isBuiltin = false,
                    defaultVolume = 0.25f
                )
            )
            refresh++
        }
    }

    val custom = Store.noiseList.filter { !it.isBuiltin && it.id != "none" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("自定义底噪", onBack)
        Text(
            "内置的棕噪音、粉噪音、白噪音、风扇声可直接在「声音设置」里选；这里用来导入自己的雨声、溪流等",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(12.dp))

        if (custom.isEmpty()) {
            Text(
                "还没有导入自定义底噪",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            custom.forEach { n ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(n.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (config.noiseId == n.id) {
                        Text("使用中", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(0.dp))
                    }
                    TextButton(onClick = {
                        Store.deleteNoise(n.id)
                        if (config.noiseId == n.id) onChange(config.copy(noiseId = "none"))
                        refresh++
                    }) { Text("删除", fontSize = 12.sp) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(onClick = { picker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("导入自定义底噪")
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "建议选一段可以无缝循环的音频（雨声、风扇、溪流）。文件不会被复制，只记住位置。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "内置四种均为算法合成的噪声，非真实录音；真实雨声需 CC0 采样。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}