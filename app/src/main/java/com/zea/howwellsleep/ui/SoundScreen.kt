package com.zea.howwellsleep.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.Store

/** 声音设置：只负责「选人声 / 选底噪 / 调音量」，导入与书签收在高级设置里 */
@Composable
fun SoundScreen(
    config: SessionConfig,
    onChange: (SessionConfig) -> Unit,
    onBack: () -> Unit,
    onOpenAdvanced: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("声音设置", onBack)

        SectionLabel("引导声音")
        Store.packs.forEach { p ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(config.copy(packId = p.id)) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = config.packId == p.id,
                    onClick = { onChange(config.copy(packId = p.id)) }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(p.name, fontSize = 16.sp)
                    Text(
                        fmtTime(p.durationMs) + if (p.isBuiltin) " · 内置" else " · 自定义",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("背景声音")
        Store.noiseList.forEach { n ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(config.copy(noiseId = n.id)) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = config.noiseId == n.id,
                    onClick = { onChange(config.copy(noiseId = n.id)) }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(n.name, fontSize = 16.sp)
                    Text(
                        when {
                            n.isNone -> "关闭底噪，只留人声"
                            n.isBuiltin -> "内置 · 90 秒无缝循环"
                            else -> "自定义"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("音量")
        VolumeRow("引导声音", config.voiceVolume) { onChange(config.copy(voiceVolume = it)) }
        VolumeRow("背景底噪", config.noiseVolume) { onChange(config.copy(noiseVolume = it)) }
        Text(
            "两轨独立调节；底噪建议 20–30%，不压人声。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )

        Spacer(Modifier.height(18.dp))
        TextButton(onClick = onOpenAdvanced) {
            Text("导入自定义音频 / 调整流程 → 高级设置", fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun VolumeRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(label, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0f..1f)
    }
}