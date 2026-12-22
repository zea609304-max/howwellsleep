package com.zea.howwellsleep.player

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.zea.howwellsleep.data.Bookmark
import com.zea.howwellsleep.data.NoiseTrack
import com.zea.howwellsleep.data.Phase
import com.zea.howwellsleep.data.PlayState
import com.zea.howwellsleep.data.SessionConfig
import com.zea.howwellsleep.data.SleepLog
import com.zea.howwellsleep.data.SoundPack
import com.zea.howwellsleep.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 双轨播放引擎：人声轨（一次性）+ 底噪轨（循环）。
 * 状态机：SPEECH → BOOKMARK_GAP → SPEECH ... → ROUND_GAP → 下一轮 → FADE → STOPPED
 * 任一音轨启动失败时进入 ERROR 并记录出错的是哪条轨，界面据此给出提示与「重试」。
 */
object Engine {

    private const val TAG = "Engine"
    private const val TICK = 250L

    private val handler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(PlayState())
    val state: StateFlow<PlayState> = _state

    private lateinit var app: Context
    private var voice: MediaPlayer? = null
    private var noise: MediaPlayer? = null

    private var pack: SoundPack? = null
    private var cfg: SessionConfig? = null
    private var noiseTrack: NoiseTrack? = null

    private var bookmarks: List<Bookmark> = emptyList()
    private var bmIndex = 0
    private var round = 1

    private var phase = Phase.IDLE
    private var gapEndAt = 0L
    private var gapTotalMs = 0L
    private var fadeStartAt = 0L
    private var fadeTotalMs = 0L

    private var sessionStartAt = 0L
    private var accumulatedMs = 0L
    private var segStartAt = 0L
    private var paused = false
    /** 以播放器实际解析出的时长为准，manifest 里的值只作参考 */
    private var effectiveDurationMs = 0L

    /** 实际生效的人声语速（setPlaybackParams 失败时退回 1.0） */
    private var appliedSpeed = 1f

    /** 出错的是哪条轨：voice / noise / nextRound；空表示正常 */
    private var errorTrack = ""
    private var errorMessage = ""

    private var focusRequest: AudioFocusRequest? = null
    private var audioManager: AudioManager? = null
    private var resumeAfterFocusGain = false

    /** 播放中回调（Service 用来刷通知） */
    var onStateChanged: (() -> Unit)? = null

    val sessionElapsedMs: Long
        get() = if (sessionStartAt == 0L) 0L
        else accumulatedMs + if (paused) 0L else (System.currentTimeMillis() - segStartAt)

    val currentPositionMs: Long
        get() = voice?.let { runCatching { it.currentPosition.toLong() }.getOrDefault(0L) } ?: 0L

    val activePack: SoundPack? get() = pack

    fun start(context: Context, p: SoundPack, c: SessionConfig, n: NoiseTrack?) {
        app = context.applicationContext
        stopPlayback(saveLog = false)

        pack = p
        cfg = c
        noiseTrack = n
        bookmarks = p.bookmarks.sortedBy { it.positionMs }
        bmIndex = 0
        round = 1
        paused = false
        accumulatedMs = 0L
        sessionStartAt = System.currentTimeMillis()
        segStartAt = sessionStartAt
        fadeStartAt = 0L
        errorTrack = ""
        errorMessage = ""
        appliedSpeed = 1f

        try {
            voice = buildPlayer(p).also { mp ->
                mp.setOnCompletionListener { onVoiceCompleted() }
                val vol = v(c.voiceVolume)
                mp.setVolume(vol, vol)
                mp.start()
                applySpeed(mp)
            }
            effectiveDurationMs = readDuration(p)
        } catch (e: Exception) {
            Log.e(TAG, "人声轨启动失败", e)
            phase = Phase.ERROR
            errorTrack = "voice"
            errorMessage = "引导声音启动失败：" + (e.message ?: "无法读取音频文件")
            emit()
            return
        }

        if (n != null && !n.isNone) {
            try {
                noise = buildNoisePlayer(n).also { mp ->
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    mp.start()
                    mp.setVolume(v(c.noiseVolume), v(c.noiseVolume))
                }
            } catch (e: Exception) {
                Log.e(TAG, "底噪轨启动失败", e)
                noise = null
                errorTrack = "noise"
                errorMessage = "背景声音启动失败，已只播放引导声音"
            }
        }

        phase = Phase.SPEECH
        requestFocus()
        handler.post(ticker)
        emit()
    }

    private fun v(x: Float): Float = if (x.isNaN()) 0f else x.coerceIn(0f, 1f)

    /** 以播放器解析出的时长为准，拿不到再退回清单里的值 */
    private fun readDuration(p: SoundPack): Long {
        val fromPlayer = runCatching { voice?.duration?.toLong() ?: 0L }.getOrDefault(0L)
        return if (fromPlayer > 5_000L) fromPlayer else p.durationMs
    }

    /**
     * 按参数调整人声语速（保持音调）。只影响播放快慢，不会让人声重播；
     * 少数设备不支持变速时退回 1.0x，其余逻辑（书签、倒计时）照常。
     */
    private fun applySpeed(mp: MediaPlayer) {
        val sp = (cfg?.voiceSpeed ?: 1f).coerceIn(0.5f, 1.5f)
        if (kotlin.math.abs(sp - 1f) < 0.001f) {
            appliedSpeed = 1f
            return
        }
        val ok = runCatching {
            val cur: PlaybackParams? = runCatching { mp.playbackParams }.getOrNull()
            val pp = cur ?: PlaybackParams()
            pp.speed = sp
            mp.playbackParams = pp
        }.onFailure { Log.w(TAG, "语速设置失败，按 1.0x 播放", it) }.isSuccess
        appliedSpeed = if (ok) sp else 1f
    }

    private fun buildPlayer(p: SoundPack): MediaPlayer {
        val mp = MediaPlayer()
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        if (p.isAsset) {
            val afd: AssetFileDescriptor = app.assets.openFd(p.assetPath)
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
        } else {
            mp.setDataSource(app, Uri.parse(p.uriString))
        }
        mp.prepare()
        return mp
    }

    private fun buildNoisePlayer(n: NoiseTrack): MediaPlayer {
        val mp = MediaPlayer()
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        if (n.isAsset) {
            val afd = app.assets.openFd(n.assetPath)
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
        } else {
            mp.setDataSource(app, Uri.parse(n.uriString))
        }
        mp.prepare()
        return mp
    }

    // ---------- 音量 ----------

    /** 播放中实时调节人声轨音量 */
    fun setVoiceVolume(f: Float) {
        val c = cfg ?: return
        val x = v(f)
        cfg = c.copy(voiceVolume = x)
        if (phase != Phase.FADE && phase != Phase.ERROR) {
            runCatching { voice?.setVolume(x, x) }
        }
    }

    /** 播放中实时调节底噪轨音量 */
    fun setNoiseVolume(f: Float) {
        val c = cfg ?: return
        val x = v(f)
        cfg = c.copy(noiseVolume = x)
        if (phase != Phase.FADE && phase != Phase.ERROR) {
            runCatching { noise?.setVolume(x, x) }
        }
    }

    // ---------- 播放控制 ----------

    fun pause() {
        if (phase == Phase.IDLE || phase == Phase.STOPPED || phase == Phase.ERROR) return
        runCatching { voice?.pause() }
        runCatching { noise?.pause() }
        accumulatedMs = sessionElapsedMs
        paused = true
        handler.removeCallbacks(ticker)
        emit()
    }

    fun resume() {
        if (phase == Phase.IDLE || phase == Phase.STOPPED || phase == Phase.ERROR) return
        segStartAt = System.currentTimeMillis()
        paused = false
        if (phase == Phase.SPEECH) runCatching { voice?.start() }
        runCatching { noise?.start() }
        handler.post(ticker)
        emit()
    }

    fun toggle() {
        if (paused) resume() else pause()
    }

    /** 跳过当前间隔，直接进入下一段/下一轮 */
    fun skipGap() {
        when (phase) {
            Phase.BOOKMARK_GAP -> {
                bmIndex++
                resumeSpeech()
            }
            Phase.ROUND_GAP -> nextRoundOrFinish()
            else -> {}
        }
    }

    fun stop() = stopPlayback(saveLog = true)

    /** 出错后的恢复：按出错音轨分别处理，不清空已设置的参数 */
    fun retryError() {
        val p = pack ?: return
        val c = cfg ?: return
        when (errorTrack) {
            "voice" -> {
                start(app, p, c, noiseTrack)
            }
            "noise" -> {
                val n = noiseTrack
                if (n != null && !n.isNone) {
                    try {
                        noise = buildNoisePlayer(n).also { mp ->
                            mp.isLooping = true
                            val vol = v(c.noiseVolume)
                            mp.setVolume(vol, vol)
                            if (!paused && phase != Phase.ERROR) mp.start()
                        }
                        errorTrack = ""
                        errorMessage = ""
                    } catch (e: Exception) {
                        Log.e(TAG, "底噪轨重试失败", e)
                        errorMessage = "背景声音仍无法启动，已只播放引导声音"
                    }
                } else {
                    errorTrack = ""
                    errorMessage = ""
                }
                emit()
            }
            "nextRound" -> {
                try {
                    voice = buildPlayer(p).also { mp ->
                        mp.setOnCompletionListener { onVoiceCompleted() }
                        val vol = v(c.voiceVolume)
                        mp.setVolume(vol, vol)
                        mp.start()
                        applySpeed(mp)
                    }
                    effectiveDurationMs = readDuration(p)
                    phase = Phase.SPEECH
                    paused = false
                    segStartAt = System.currentTimeMillis()
                    errorTrack = ""
                    errorMessage = ""
                    runCatching { noise?.start() }
                    handler.post(ticker)
                } catch (e: Exception) {
                    Log.e(TAG, "下一轮重试失败", e)
                    errorMessage = "下一轮仍无法启动：" + (e.message ?: "无法读取音频文件")
                }
                emit()
            }
            else -> {}
        }
    }

    private fun stopPlayback(saveLog: Boolean) {
        handler.removeCallbacks(ticker)
        val endedAt = System.currentTimeMillis()
        val active = sessionElapsedMs
        val wasStarted = sessionStartAt != 0L && phase != Phase.IDLE

        runCatching { voice?.stop() }
        runCatching { voice?.release() }
        runCatching { noise?.stop() }
        runCatching { noise?.release() }
        voice = null
        noise = null
        abandonFocus()

        if (saveLog && wasStarted && pack != null && active > 30_000) {
            Store.addLog(
                SleepLog(
                    id = endedAt,
                    startedAt = sessionStartAt,
                    endedAt = endedAt,
                    activeMs = active,
                    completed = phase == Phase.STOPPED || round >= (cfg?.rounds ?: 1),
                    packName = pack?.name ?: "",
                    noiseName = noiseTrack?.name ?: "无",
                    intervalMin = cfg?.intervalMin ?: 0
                )
            )
        }

        phase = Phase.IDLE
        paused = false
        sessionStartAt = 0L
        accumulatedMs = 0L
        errorTrack = ""
        errorMessage = ""
        emit()
    }

    // ---------- 状态机 ----------

    private val ticker = object : Runnable {
        override fun run() {
            if (paused) return

            when (phase) {
                Phase.SPEECH -> {
                    val mp = voice ?: return
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    // 逐句停顿：每到书签位置停 effPause 秒；没有停顿的书签只推进段落提示
                    var guard = 0
                    while (guard++ < bookmarks.size) {
                        val next = bookmarks.getOrNull(bmIndex) ?: break
                        if (pos < next.positionMs) break
                        val p = effPause(next)
                        if (p > 0) {
                            startGap(p)
                            break
                        }
                        bmIndex++
                    }
                    if (sessionElapsedMs >= capMs()) {
                        beginFade()
                    }
                }
                Phase.BOOKMARK_GAP, Phase.ROUND_GAP -> {
                    if (System.currentTimeMillis() >= gapEndAt) {
                        if (phase == Phase.BOOKMARK_GAP) {
                            bmIndex++
                            resumeSpeech()
                        } else {
                            nextRoundOrFinish()
                        }
                    }
                }
                Phase.FADE -> {
                    // 渐弱只依赖底噪也能走完：人声可能已经释放或启动失败
                    val elapsed = System.currentTimeMillis() - fadeStartAt
                    val k = (1f - elapsed.toFloat() / fadeTotalMs).coerceIn(0f, 1f)
                    runCatching { voice?.setVolume(k * v(cfg?.voiceVolume ?: 1f), k * v(cfg?.voiceVolume ?: 1f)) }
                    runCatching { noise?.setVolume(v(k * (cfg?.noiseVolume ?: 0f)), v(k * (cfg?.noiseVolume ?: 0f))) }
                    if (elapsed >= fadeTotalMs) {
                        stopPlayback(saveLog = true)
                        return
                    }
                }
                else -> {}
            }
            emit()
            handler.postDelayed(this, TICK)
        }
    }

    private fun capMs(): Long = (cfg?.totalCapMin ?: 40) * 60_000L

    private fun fadeMs(): Long = ((cfg?.fadeSec ?: 30) * 1000L).coerceAtLeast(1000L)

    private fun effDurMs(): Long =
        if (effectiveDurationMs > 0) effectiveDurationMs else (pack?.durationMs ?: 0L)

    /** 书签处实际停顿时长：书签自带额外静默 + 模板的逐句停顿 */
    private fun effPause(b: Bookmark): Long = b.silenceMs + sentencePauseMs()

    private fun sentencePauseMs(): Long = (cfg?.sentencePauseSec ?: 0).coerceAtLeast(0) * 1000L

    /** 从音频位置 pos（媒体时间）起到本遍结束还需的真实时间 */
    private fun voiceRealMsFrom(posMs: Long): Long {
        val rest = (effDurMs() - posMs).coerceAtLeast(0L)
        return (rest / appliedSpeed.coerceAtLeast(0.5f)).toLong()
    }

    private fun pausesFrom(idx: Int): Long =
        (idx until bookmarks.size).sumOf { effPause(bookmarks[it]) }

    private fun roundFullMs(): Long = voiceRealMsFrom(0L) + pausesFrom(0)

    /** 当前正在念的段落：已经越过的最近一个书签（还没到第一个书签时显示第一个） */
    private fun currentSectionLabel(pos: Long): String {
        if (bookmarks.isEmpty()) return ""
        var idx = -1
        for (i in bookmarks.indices) {
            if (bookmarks[i].positionMs <= pos) idx = i else break
        }
        return bookmarks[if (idx < 0) 0 else idx].label
    }

    /** 当前这一轮之后剩余轮数需要的时长（含轮间间隔） */
    private fun roundsAfterThis(): Long {
        val c = cfg ?: return 0L
        val rest = (c.rounds.coerceAtLeast(1) - round).coerceAtLeast(0)
        val gap = c.intervalMin.coerceAtLeast(0) * 60_000L
        return rest * (roundFullMs() + gap)
    }

    private fun startGap(silenceMs: Long) {
        val mp = voice ?: return
        runCatching { mp.pause() }
        phase = Phase.BOOKMARK_GAP
        gapTotalMs = silenceMs
        gapEndAt = System.currentTimeMillis() + silenceMs
    }

    private fun resumeSpeech() {
        phase = Phase.SPEECH
        runCatching { voice?.start() }
        runCatching { noise?.start() }
    }

    private fun onVoiceCompleted() {
        // 渐弱/出错/停止过程中人声自然播完，不再触发新一轮
        if (phase != Phase.SPEECH) return
        val c = cfg ?: return
        // 只有一轮（默认）时，播完直接淡出结束；不会重播
        if (round >= c.rounds.coerceAtLeast(1)) {
            beginFade()
            return
        }
        if (c.intervalMin <= 0) {
            nextRoundOrFinish(immediate = true)
        } else {
            phase = Phase.ROUND_GAP
            gapTotalMs = c.intervalMin * 60_000L
            gapEndAt = System.currentTimeMillis() + gapTotalMs
        }
        emit()
    }

    private fun nextRoundOrFinish(immediate: Boolean = false) {
        val c = cfg ?: return
        if (round >= c.rounds) {
            beginFade()
            return
        }
        round++
        bmIndex = 0
        val p = pack ?: return
        runCatching { voice?.release() }
        voice = null
        try {
            voice = buildPlayer(p).also { mp ->
                mp.setOnCompletionListener { onVoiceCompleted() }
                val vol = v(c.voiceVolume)
                mp.setVolume(vol, vol)
                mp.start()
                applySpeed(mp)
            }
            effectiveDurationMs = readDuration(p)
            phase = Phase.SPEECH
        } catch (e: Exception) {
            Log.e(TAG, "下一轮启动失败", e)
            runCatching { noise?.pause() }
            phase = Phase.ERROR
            errorTrack = "nextRound"
            errorMessage = "第 $round 轮引导声音启动失败：" + (e.message ?: "无法读取音频文件")
        }
        emit()
    }

    private fun beginFade() {
        if (phase == Phase.FADE) return
        phase = Phase.FADE
        fadeStartAt = System.currentTimeMillis()
        fadeTotalMs = ((cfg?.fadeSec ?: 30) * 1000L).coerceAtLeast(1000L)
        emit()
    }

    private fun emit() {
        val p = pack
        val c = cfg
        val pos = currentPositionMs
        val dur = effDurMs()
        val now = System.currentTimeMillis()
        val calc = when (phase) {
            Phase.SPEECH -> voiceRealMsFrom(pos) + pausesFrom(bmIndex) + roundsAfterThis() + fadeMs()
            Phase.BOOKMARK_GAP ->
                (gapEndAt - now).coerceAtLeast(0L) + voiceRealMsFrom(pos) +
                    pausesFrom(bmIndex + 1) + roundsAfterThis() + fadeMs()
            Phase.ROUND_GAP ->
                (gapEndAt - now).coerceAtLeast(0L) + roundsAfterThis() + fadeMs()
            Phase.FADE -> (fadeStartAt + fadeTotalMs - now).coerceAtLeast(0L)
            else -> 0L
        }
        // 总时长上限会提前触发淡出，倒计时不超过剩余的上限时间
        val remain = if (phase == Phase.SPEECH || phase == Phase.BOOKMARK_GAP || phase == Phase.ROUND_GAP) {
            calc.coerceAtMost((capMs() - sessionElapsedMs).coerceAtLeast(0L))
        } else calc
        val active = !paused && phase != Phase.IDLE && phase != Phase.STOPPED && phase != Phase.ERROR
        val voiceOn = voice != null && active && phase == Phase.SPEECH
        val noiseOn = noise != null && active
        _state.value = PlayState(
            phase = phase,
            round = round.coerceAtMost(c?.rounds ?: round),
            totalRounds = c?.rounds ?: 1,
            positionMs = pos,
            durationMs = dur,
            remainMs = remain,
            packName = p?.name ?: "",
            noiseName = noiseTrack?.name ?: "无",
            bookmarkLabel = if (phase == Phase.SPEECH) currentSectionLabel(pos)
                else bookmarks.getOrNull(bmIndex)?.label ?: "",
            isPlaying = active,
            sessionElapsedMs = sessionElapsedMs,
            voiceActive = voiceOn,
            noiseActive = noiseOn,
            errorTrack = errorTrack,
            errorMessage = errorMessage
        )
        onStateChanged?.invoke()
    }

    // ---------- 音频焦点 ----------

    private fun requestFocus() {
        if (!::app.isInitialized) return
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = am
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> {
                        resumeAfterFocusGain = false
                        pause()
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        resumeAfterFocusGain = !paused
                        pause()
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> if (resumeAfterFocusGain) resume()
                }
            }
            .build()
        focusRequest = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun abandonFocus() {
        focusRequest?.let { runCatching { audioManager?.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }
}