package com.zea.howwellsleep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.BackHandler
import com.zea.howwellsleep.data.Phase
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.Store
import com.zea.howwellsleep.player.Engine
import com.zea.howwellsleep.player.PlaybackService

enum class Screen { HOME, SESSION, PACKS, NOISE, LOGS, TUTORIAL, TEXT, ABOUT, SETTINGS }

@Composable
fun HowWellApp(initialScreen: Screen = Screen.HOME) {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf(initialScreen) }
    var config by remember { mutableStateOf(Store.loadConfig()) }
    var showPreflight by remember { mutableStateOf(false) }
    val state by Engine.state.collectAsState()

    fun doStart() {
        val p = Store.getPack(config.packId) ?: Store.defaultPack()
        val n = Store.getNoise(config.noiseId)
        Engine.start(ctx, p, config, n)
        PlaybackService.start(ctx)
    }

    fun onStartClick() {
        if (Store.shouldShowPreflight()) showPreflight = true else doStart()
    }

    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            Screen.HOME -> HomeScreen(
                state = state,
                config = config,
                idleTotalMs = remember(config) {
                    val p = Store.getPack(config.packId) ?: Store.defaultPack()
                    val gap = config.intervalMin.coerceAtLeast(0) * 60_000L
                    val rounds = config.rounds.coerceAtLeast(1)
                    rounds * p.durationMs + gap * (rounds - 1) + config.fadeSec * 1000L
                },
                onStart = { onStartClick() },
                onToggle = { Engine.toggle() },
                onSkip = { Engine.skipGap() },
                onStop = {
                    Engine.stop()
                    PlaybackService.stop(ctx)
                },
                onNavigate = { screen = it }
            )

            Screen.SESSION -> SessionSettingsScreen(
                config = config,
                onChange = {
                    config = it
                    Store.saveConfig(it)
                },
                onBack = { screen = Screen.HOME }
            )

            Screen.PACKS -> PacksScreen(
                config = config,
                onConfigChange = {
                    config = it
                    Store.saveConfig(it)
                },
                onBack = { screen = Screen.HOME }
            )

            Screen.NOISE -> NoiseScreen(
                config = config,
                onChange = {
                    config = it
                    Store.saveConfig(it)
                },
                onBack = { screen = Screen.HOME }
            )

            Screen.LOGS -> LogScreen(onBack = { screen = Screen.HOME })
            Screen.TUTORIAL -> TutorialScreen(
                onBack = { screen = Screen.HOME },
                onOpenText = { screen = Screen.TEXT }
            )
            Screen.TEXT -> PracticeTextScreen(onBack = { screen = Screen.TUTORIAL })
            Screen.ABOUT -> AboutScreen(onBack = { screen = Screen.HOME })
            Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.HOME })
        }

        if (showPreflight) {
            PreflightDialog(
                onDismiss = { showPreflight = false },
                onConfirm = {
                    Store.markPreflightShown()
                    showPreflight = false
                    doStart()
                }
            )
        }
    }
}

fun phaseText(p: Phase): String = when (p) {
    Phase.IDLE -> "准备开始"
    Phase.SPEECH -> "引导中"
    Phase.BOOKMARK_GAP -> "停顿 · 让意念沉浸"
    Phase.ROUND_GAP -> "间隔 · 纯底噪"
    Phase.FADE -> "渐弱 · 即将结束"
    Phase.STOPPED -> "已结束"
}

fun fmtTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
fun HomeScreen(
    state: com.zea.howwellsleep.data.PlayState,
    config: SessionConfig,
    idleTotalMs: Long,
    onStart: () -> Unit,
    onToggle: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val playing = state.phase != Phase.IDLE
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 20.dp)
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            "好眠",
            fontSize = 30.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            if (playing) state.packName else "卧姿助眠内观操",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (playing) fmtTime(state.remainMs) else fmtTime(idleTotalMs),
                    fontSize = 84.sp,
                    fontWeight = FontWeight.Thin,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (playing) phaseText(state.phase) else "准备好就躺下吧 · 全程 ${fmtTime(idleTotalMs)}",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (playing) {
                    Text(
                        "第 ${state.round} / ${state.totalRounds} 轮   ·   已用 ${fmtTime(state.sessionElapsedMs)}",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.phase == Phase.SPEECH && state.bookmarkLabel.isNotEmpty()) {
                        Text(
                            "现在：${state.bookmarkLabel}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    Text(
                        "底噪：${Store.getNoise(config.noiseId)?.name ?: "无"}   ·   间隔 ${config.intervalMin} 分   ·   ${config.rounds} 轮",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!playing) {
            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("开始", fontSize = 18.sp)
            }
        } else {
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Text(if (state.isPlaying) "暂停" else "继续", fontSize = 18.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    enabled = state.phase == Phase.BOOKMARK_GAP || state.phase == Phase.ROUND_GAP
                ) { Text("跳过间隔") }
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) { Text("停止") }
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NavText("参数") { onNavigate(Screen.SESSION) }
            NavText("声音") { onNavigate(Screen.PACKS) }
            NavText("底噪") { onNavigate(Screen.NOISE) }
            NavText("日志") { onNavigate(Screen.LOGS) }
            NavText("教程") { onNavigate(Screen.TUTORIAL) }
            NavText("设置") { onNavigate(Screen.SETTINGS) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun NavText(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
        Text(label, fontSize = 13.sp)
    }
}

/** 开始前提醒：每天只弹一次 */
@Composable
fun PreflightDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF2000000))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = 40.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("✕", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "开始之前，先记住四件事",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(28.dp))

                Tip("慢，是精髓", "意念移动像蜗牛爬行一样，越慢越深入。")
                Tip("不追求完美", "走神非常正常，觉察到以后，温柔地带回来就好。")
                Tip("动作极小", "除了脚踝轻微勾伸，其余全部用“意念”完成，避免唤醒身体。")
                Tip("每晚坚持", "连续练习 7–14 天，入睡时间会明显缩短，白天也更清醒专注。")

                Spacer(Modifier.height(20.dp))
                Text(
                    "祝您今晚一躺就松，一闭眼就睡着，睡到自然醒 🌙",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start
                )
                Spacer(Modifier.height(36.dp))
                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) { Text("开始引导", fontSize = 17.sp) }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("稍后", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "每天只出现一次，可在设置中关闭",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun Tip(title: String, body: String) {
    Column(modifier = Modifier.padding(bottom = 22.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text(body, fontSize = 15.sp, lineHeight = 24.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
