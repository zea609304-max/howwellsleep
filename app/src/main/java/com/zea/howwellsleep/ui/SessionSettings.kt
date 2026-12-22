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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.zea.howwellsleep.data.estimatedTotalMs
import kotlin.math.roundToInt

@Composable
fun SessionSettingsScreen(
    config: SessionConfig,
    onChange: (SessionConfig) -> Unit,
    onBack: () -> Unit
) {
    val pack = Store.getPack(config.packId) ?: Store.defaultPack()
    val totalMin = ((config.estimatedTotalMs(pack) + 30_000) / 60_000).coerceAtLeast(1)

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
            listOf("标准", "长版", "超长版").forEach { name ->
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
        Spacer(Modifier.height(8.dp))
        Text(
            "时长靠语速和每个段落之间的停顿来调节；引导音频始终只完整播一遍，不会重复",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.outline
        )

        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("预计时长", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("约 $totalMin 分钟", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                val roundsN = config.rounds.coerceAtLeast(1)
                Text(
                    "语速 ${fmtSpeed(config.voiceSpeed)}x · " +
                        (if (config.sentencePauseSec > 0) "每段停 ${fmtPause(config.sentencePauseSec)} · " else "段间不停顿 · ") +
                        (if (roundsN > 1) "播 $roundsN 遍" else "只播 1 遍"),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        SpeedRow(
            value = config.voiceSpeed,
            onChange = { onChange(config.copy(voiceSpeed = it, templateName = "自定义")) }
        )

        StepperRow(
            title = "每段停顿（逐句停顿）",
            value = fmtPause(config.sentencePauseSec),
            hint = "人声播到每个书签（段落开头）时停一会儿，只留底噪；最长 3 分钟，与书签自带的额外静默叠加",
            value2 = config.sentencePauseSec,
            range = 0..180,
            step = ::pauseStep
        ) {
            onChange(config.copy(sentencePauseSec = it, templateName = "自定义"))
        }

        StepperRow(
            title = "循环轮数",
            value = "${config.rounds} 轮",
            hint = "默认 1 轮 = 只播一遍；只有手动调大才会把整段引导从头重播",
            value2 = config.rounds,
            range = 1..5
        ) {
            onChange(config.copy(rounds = it, templateName = "自定义"))
        }

        StepperRow(
            title = "轮间间隔",
            value = "${config.intervalMin} 分钟",
            hint = "只在循环轮数大于 1 时生效：一轮播完只用底噪停一会儿",
            value2 = config.intervalMin,
            range = 0..15
        ) {
            onChange(config.copy(intervalMin = it, templateName = "自定义"))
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
        Text(
            "底噪音量请到「声音设置」里调",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "当前模板：${config.templateName}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SpeedRow(value: Float, onChange: (Float) -> Unit) {
    val min = 0.75f
    val max = 1.15f
    val step = 0.05f
    fun clamp(x: Float): Float = ((x * 100).roundToInt() / 100f).coerceIn(min, max)

    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("语速", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { if (value > min + 0.001f) onChange(clamp(value - step)) }) {
                    Text("−", fontSize = 20.sp)
                }
                Text("${fmtSpeed(value)}x", fontSize = 16.sp)
                TextButton(onClick = { if (value < max - 0.001f) onChange(clamp(value + step)) }) {
                    Text("+", fontSize = 20.sp)
                }
            }
        }
        Text(
            "越慢越舒缓，不改变音调；音频只播一遍，不会因为调慢而重播",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun StepperRow(
    title: String,
    value: String,
    hint: String,
    value2: Int,
    range: IntRange = 0..30,
    step: (Int) -> Int = { stepOf(range) },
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
                TextButton(onClick = {
                    if (value2 > range.first) onChange((value2 - step(value2)).coerceAtLeast(range.first))
                }) {
                    Text("−", fontSize = 20.sp)
                }
                Text(value, fontSize = 16.sp)
                TextButton(onClick = {
                    if (value2 < range.last) onChange((value2 + step(value2)).coerceAtMost(range.last))
                }) {
                    Text("+", fontSize = 20.sp)
                }
            }
        }
        Text(hint, fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.outline)
    }
}

/** 每段停顿的步进：20 秒以内 1 秒一档，60 秒以内 5 秒一档，再往上 10 秒一档 */
private fun pauseStep(v: Int): Int = if (v < 20) 1 else if (v < 60) 5 else 10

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