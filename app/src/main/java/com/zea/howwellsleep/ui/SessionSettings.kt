package com.zea.howwellsleep.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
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

@Composable
fun SessionSettingsScreen(
    config: SessionConfig,
    onChange: (SessionConfig) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("流程参数", onBack)

        Text("预设模板", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("标准", "长版", "极简").forEach { name ->
                AssistChip(
                    onClick = { onChange(Store.applyTemplate(name)) },
                    label = {
                        Text(
                            name + if (config.templateName == name) " ✓" else "",
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        StepperRow(
            title = "轮间间隔",
            value = "${config.intervalMin} 分钟",
            hint = "一轮播完后，只用底噪的声音停一会儿",
            value2 = config.intervalMin
        ) {
            onChange(config.copy(intervalMin = it, templateName = "自定义"))
        }
        StepperRow(
            title = "循环轮数",
            value = "${config.rounds} 轮",
            hint = "引导音频播放几遍",
            value2 = config.rounds
        ) {
            onChange(config.copy(rounds = it, templateName = "自定义"))
        }
        StepperRow(
            title = "总时长上限",
            value = "${config.totalCapMin} 分钟",
            hint = "到点强制淡出，防止整夜播放耗电",
            value2 = config.totalCapMin,
            range = 15..90
        ) {
            onChange(config.copy(totalCapMin = it, templateName = "自定义"))
        }
        StepperRow(
            title = "淡出时长",
            value = "${config.fadeSec} 秒",
            hint = "结束时慢慢变轻，不突兀",
            value2 = config.fadeSec,
            range = 10..60
        ) {
            onChange(config.copy(fadeSec = it, templateName = "自定义"))
        }

        Spacer(Modifier.height(8.dp))
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("底噪音量", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("${(config.noiseVolume * 100).toInt()}%", fontSize = 16.sp)
            }
            Slider(
                value = config.noiseVolume,
                onValueChange = {
                    onChange(config.copy(noiseVolume = it, templateName = "自定义"))
                },
                valueRange = 0f..1f
            )
            Text(
                "建议 20–30%，不压人声",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline
            )
        }

        Spacer(Modifier.height(32.dp))
        Text(
            "当前模板：${config.templateName}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun StepperRow(
    title: String,
    value: String,
    hint: String,
    value2: Int,
    range: IntRange = 0..30,
    onChange: (Int) -> Unit
) {
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { if (value2 > range.first) onChange(value2 - stepOf(range)) }) {
                    Text("−", fontSize = 20.sp)
                }
                Text(value, fontSize = 16.sp)
                TextButton(onClick = { if (value2 < range.last) onChange(value2 + stepOf(range)) }) {
                    Text("+", fontSize = 20.sp)
                }
            }
        }
        Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
    }
}

private fun stepOf(range: IntRange): Int = if (range.last <= 10) 1 else if (range.last <= 30) 1 else 5

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
            Text("‹ 返回", fontSize = 15.sp)
        }
        Spacer(Modifier.height(0.dp))
        Text(
            title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
