package com.zea.howwellsleep.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zea.howwellsleep.data.Phase
import com.zea.howwellsleep.data.PlayState
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.Store
import com.zea.howwellsleep.data.estimatedTotalMs
import com.zea.howwellsleep.player.Engine
import com.zea.howwellsleep.player.PlaybackService

enum class Screen { HOME, SOUND, SESSION, PACKS, NOISE, LOGS, TUTORIAL, TEXT, ABOUT, SETTINGS, TIPS }

@Composable
fun HowWellApp(initialScreen: Screen = Screen.HOME) {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf(initialScreen) }
    var config by remember { mutableStateOf(Store.loadConfig()) }
    val state by Engine.state.collectAsState()

    fun save(c: SessionConfig) {
        config = c
        Store.saveConfig(c)
    }

    fun doStart() {
        val p = Store.getPack(config.packId) ?: Store.defaultPack()
        val n = Store.getNoise(config.noiseId)
        Engine.start(ctx, p, config, n)
        PlaybackService.start(ctx)
    }

    val backTo: (Screen) -> Screen = { s ->
        when (s) {
            Screen.SESSION, Screen.PACKS, Screen.NOISE, Screen.LOGS, Screen.ABOUT, Screen.TIPS, Screen.TUTORIAL -> Screen.SETTINGS
            Screen.TEXT -> Screen.TUTORIAL
            else -> Screen.HOME
        }
    }

    BackHandler(enabled = screen != Screen.HOME) { screen = backTo(screen) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when (screen) {
            Screen.HOME -> HomeScreen(
                state = state,
                config = config,
                idleTotalMs = remember(config) {
                    val p = Store.getPack(config.packId) ?: Store.defaultPack()
                    config.estimatedTotalMs(p)
                },
                onStart = { doStart() },
                onToggle = { Engine.toggle() },
                onSkip = { Engine.skipGap() },
                onStop = {
                    Engine.stop()
                    PlaybackService.stop(ctx)
                },
                onRetry = {
                    Engine.retryError()
                    PlaybackService.start(ctx)
                },
                onVoiceVolume = { v ->
                    save(config.copy(voiceVolume = v))
                    Engine.setVoiceVolume(v)
                },
                onNoiseVolume = { v ->
                    save(config.copy(noiseVolume = v))
                    Engine.setNoiseVolume(v)
                },
                onNavigate = { screen = it }
            )

            Screen.SOUND -> SoundScreen(
                config = config,
                onChange = { save(it) },
                onBack = { screen = Screen.HOME },
                onOpenAdvanced = { screen = Screen.SETTINGS }
            )

            Screen.SESSION -> SessionSettingsScreen(
                config = config,
                onChange = { save(it) },
                onBack = { screen = Screen.SETTINGS }
            )

            Screen.PACKS -> PacksScreen(
                config = config,
                onConfigChange = { save(it) },
                onBack = { screen = Screen.SETTINGS }
            )

            Screen.NOISE -> NoiseScreen(
                config = config,
                onChange = { save(it) },
                onBack = { screen = Screen.SETTINGS }
            )

            Screen.LOGS -> LogScreen(onBack = { screen = Screen.SETTINGS })
            Screen.TUTORIAL -> TutorialScreen(
                onBack = { screen = Screen.SETTINGS },
                onOpenText = { screen = Screen.TEXT }
            )
            Screen.TEXT -> PracticeTextScreen(onBack = { screen = Screen.TUTORIAL })
            Screen.ABOUT -> AboutScreen(onBack = { screen = Screen.SETTINGS })
            Screen.SETTINGS -> SettingsScreen(
                onBack = { screen = Screen.HOME },
                onNavigate = { screen = it }
            )
            Screen.TIPS -> TipsScreen(onBack = { screen = Screen.SETTINGS })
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
    Phase.ERROR -> "播放中断"
}

fun fmtTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

/** 语速显示：1 → "1.0"，0.85 → "0.85"，1.1 → "1.1" */
fun fmtSpeed(x: Float): String {
    val s = "%.2f".format(x).trimEnd('0')
    return if (s.endsWith(".")) s + "0" else s
}

/** 停顿显示：15 → "15 秒"，120 → "2 分钟"，115 → "1 分 55 秒" */
fun fmtPause(sec: Int): String = when {
    sec <= 0 -> "0 秒"
    sec < 60 -> "$sec 秒"
    sec % 60 == 0 -> "${sec / 60} 分钟"
    else -> "${sec / 60} 分 ${sec % 60} 秒"
}

@Composable
fun HomeScreen(
    state: PlayState,
    config: SessionConfig,
    idleTotalMs: Long,
    onStart: () -> Unit,
    onToggle: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onVoiceVolume: (Float) -> Unit,
    onNoiseVolume: (Float) -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val active = state.phase != Phase.IDLE && state.phase != Phase.STOPPED
    if (active) {
        PlayerView(
            state = state,
            config = config,
            onToggle = onToggle,
            onSkip = onSkip,
            onStop = onStop,
            onRetry = onRetry,
            onVoiceVolume = onVoiceVolume,
            onNoiseVolume = onNoiseVolume
        )
    } else {
        IdleView(
            config = config,
            idleTotalMs = idleTotalMs,
            onStart = onStart,
            onNavigate = onNavigate
        )
    }
}

/** 首页：一张卡片三行信息 + 一个「开始睡眠」，其余都收进声音设置 / 高级设置 */
@Composable
private fun IdleView(
    config: SessionConfig,
    idleTotalMs: Long,
    onStart: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val pack = Store.getPack(config.packId) ?: Store.defaultPack()
    val noise = Store.getNoise(config.noiseId)
    val minutes = ((idleTotalMs + 30_000) / 60_000).coerceAtLeast(1)
    val cardBg = Color(0xFF101C24)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(44.dp))
        Text(
            "好眠",
            fontSize = 30.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "让身体慢慢放松，让睡眠自然发生",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(26.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = cardBg
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MoonGlyph(modifier = Modifier.size(46.dp), cardBg = cardBg)
                Spacer(Modifier.height(14.dp))
                Text(
                    "今晚，好好休息",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "准备好了吗？",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))
                HorizontalDivider(color = Color(0xFF263541))
                Spacer(Modifier.height(6.dp))

                CardRow("引导声音", pack.name) { onNavigate(Screen.SOUND) }
                CardRow("背景声音", noise?.name ?: "无") { onNavigate(Screen.SOUND) }
                CardRow("预计时长", "约 $minutes 分钟") { }

                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(62.dp),
                    shape = RoundedCornerShape(31.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text("开始睡眠", fontSize = 19.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onNavigate(Screen.SOUND) }) {
                        Text("声音设置", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("·", fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
                    TextButton(onClick = { onNavigate(Screen.SETTINGS) }) {
                        Text("高级设置", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Text(
            "完全离线 · 不联网 · 不收集数据",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MoonGlyph(modifier: Modifier = Modifier, cardBg: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = w * 0.33f
        val moon = Color(0xFFE9DDB8)
        drawCircle(moon, radius = r, center = Offset(w * 0.46f, h * 0.56f))
        drawCircle(cardBg, radius = r * 0.86f, center = Offset(w * 0.61f, h * 0.43f))
        drawCircle(moon, radius = w * 0.045f, center = Offset(w * 0.80f, h * 0.24f))
    }
}

@Composable
private fun CardRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(value, fontSize = 15.sp, color = Color(0xFFC9B98E))
    }
}

/** 播放界面：两条音轨各自的状态与音量，一屏看清；屏幕压暗减少刺激 */
@Composable
private fun PlayerView(
    state: PlayState,
    config: SessionConfig,
    onToggle: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onVoiceVolume: (Float) -> Unit,
    onNoiseVolume: (Float) -> Unit
) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = view.context.findActivity()?.window
        val old = window?.attributes?.screenBrightness
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = 0.03f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = old ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    val paused = state.phase != Phase.ERROR && !state.isPlaying
    val hasNoise = state.noiseName != "无" && config.noiseId != "none"

    val voiceStatus = when {
        state.phase == Phase.ERROR && state.errorTrack == "voice" -> "启动失败"
        state.phase == Phase.ERROR && state.errorTrack == "nextRound" -> "下一轮启动失败"
        paused -> "已暂停"
        state.phase == Phase.SPEECH -> "播放中"
        state.phase == Phase.BOOKMARK_GAP -> "停顿中"
        state.phase == Phase.ROUND_GAP -> "轮间休息"
        state.phase == Phase.FADE -> "渐弱中"
        else -> "—"
    }
    val noiseStatus = when {
        !hasNoise -> "未开启"
        state.errorTrack == "noise" -> "启动失败"
        paused -> "已暂停"
        state.noiseActive -> "播放中"
        else -> "已关闭"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("好眠", fontSize = 20.sp, fontWeight = FontWeight.Light)
            Text(
                when {
                    state.phase == Phase.ERROR -> "播放中断"
                    state.totalRounds > 1 -> "第 ${state.round} / ${state.totalRounds} 轮"
                    else -> "单遍播放"
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = fmtTime(state.remainMs),
                fontSize = 78.sp,
                fontWeight = FontWeight.Thin,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = phaseText(state.phase),
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.phase == Phase.SPEECH && state.bookmarkLabel.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "现在：${state.bookmarkLabel}",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "已用 ${fmtTime(state.sessionElapsedMs)} · " +
                    if (state.totalRounds > 1) "共 ${state.totalRounds} 轮" else "单遍",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline
            )
            if (state.totalRounds <= 1) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "语速 ${fmtSpeed(config.voiceSpeed)}x" +
                        if (config.sentencePauseSec > 0) " · 每段停 ${fmtPause(config.sentencePauseSec)}" else " · 段间不停顿",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }

        TrackCard(
            title = "引导声音",
            name = state.packName.ifEmpty { config.packId },
            status = voiceStatus,
            on = state.voiceActive,
            volume = config.voiceVolume,
            showVolume = true,
            onVolume = onVoiceVolume
        )
        Spacer(Modifier.height(10.dp))
        TrackCard(
            title = "背景声音",
            name = state.noiseName,
            status = noiseStatus,
            on = state.noiseActive,
            volume = config.noiseVolume,
            showVolume = hasNoise,
            onVolume = onNoiseVolume
        )

        if (state.errorMessage.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
            ) {
                Text(
                    state.errorMessage,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = Color(0xFFF3B7C1),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        if (state.phase == Phase.ERROR) {
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                shape = RoundedCornerShape(30.dp)
            ) {
                Text("重试", fontSize = 18.sp)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onStop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Text("结束", fontSize = 15.sp)
            }
        } else {
            Button(
                onClick = onToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                shape = RoundedCornerShape(30.dp)
            ) {
                Text(if (state.isPlaying) "暂停" else "继续", fontSize = 18.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    enabled = state.phase == Phase.BOOKMARK_GAP || state.phase == Phase.ROUND_GAP
                ) { Text("跳过间隔", fontSize = 14.sp) }
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) { Text("停止", fontSize = 14.sp) }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun TrackCard(
    title: String,
    name: String,
    status: String,
    on: Boolean,
    volume: Float,
    showVolume: Boolean,
    onVolume: (Float) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    (if (on) "● " else "○ ") + status,
                    fontSize = 12.sp,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                )
            }
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (showVolume) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("音量", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                    Slider(
                        value = volume,
                        onValueChange = onVolume,
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Text(
                        "${(volume * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}

/** 练习前的四个提醒，从高级设置里进入，不再每次起播拦一次 */
@Composable
fun TipsScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        ScreenHeader("练习前四个提醒", onBack)
        Text(
            "开始之前，先记住四件事",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))

        Tip("慢，是精髓", "意念移动像蜗牛爬行一样，越慢越深入。")
        Tip("不追求完美", "走神非常正常，觉察到以后，温柔地带回来就好。")
        Tip("动作极小", "除了脚踝轻微勾伸，其余全部用“意念”完成，避免唤醒身体。")
        Tip("每晚坚持", "连续练习 7–14 天，入睡时间会明显缩短，白天也更清醒专注。")

        Spacer(Modifier.height(10.dp))
        Text(
            "祝您今晚一躺就松，一闭眼就睡着，睡到自然醒 🌙",
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "这是养生辅助练习，不是医疗手段，不能替代药物治疗失眠；严重或长期失眠请就医。",
            fontSize = 12.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.outline
        )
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}