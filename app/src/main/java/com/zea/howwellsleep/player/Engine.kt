package com.zea.howwellsleep.player

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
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

        try {
            voice = buildPlayer(p).also { mp ->
                mp.setOnCompletionListener { onVoiceCompleted() }
                mp.setVolume(1f, 1f)
                mp.start()
            }
            effectiveDurationMs = readDuration(p)
        } catch (e: Exception) {
            Log.e(TAG, "人声轨启动失败", e)
            phase = Phase.STOPPED
            emit()
            return
        }

        if (n != null && !n.isNone) {
            try {
                noise = buildNoisePlayer(n).also { mp ->
                    mp.isLooping = true
                    mp.setVolume(v(0f), v(0f))
                    mp.start()
                    mp.setVolume(v(c.noiseVolume), v(c.noiseVolume))
                }
            } catch (e: Exception) {
                Log.e(TAG, "底噪轨启动失败", e)
                noise = null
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

    private fun buildPlayer(p: SoundPack): MediaPlayer {        val mp = MediaPlayer()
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

    // ---------- 播放控制 ----------

    fun pause() {
        if (phase == Phase.IDLE || phase == Phase.STOPPED) return
        runCatching { voice?.pause() }
        runCatching { noise?.pause() }
        accumulatedMs = sessionElapsedMs
        paused = true
        handler.removeCallbacks(ticker)
        emit()
    }

    fun resume() {
        if (phase == Phase.IDLE || phase == Phase.STOPPED) return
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
        emit()
    }

    // ---------- 状态机 ----------

    private val ticker = object : Runnable {
        override fun run() {
            if (paused) return
            val mp = voice ?: return

            when (phase) {
                Phase.SPEECH -> {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    val next = bookmarks.getOrNull(bmIndex)
                    if (next != null && pos >= next.positionMs && next.silenceMs > 0) {
                        startGap(next.silenceMs)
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
                    val elapsed = System.currentTimeMillis() - fadeStartAt
                    val k = (1f - elapsed.toFloat() / fadeTotalMs).coerceIn(0f, 1f)
                    runCatching { voice?.setVolume(k, k) }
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
        val c = cfg ?: return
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
                mp.setVolume(1f, 1f)
                mp.start()
            }
            effectiveDurationMs = readDuration(p)
            phase = Phase.SPEECH
        } catch (e: Exception) {
            Log.e(TAG, "下一轮启动失败", e)
            beginFade()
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
        val dur = if (effectiveDurationMs > 0) effectiveDurationMs else (p?.durationMs ?: 0L)
        val remain = when (phase) {
            Phase.BOOKMARK_GAP, Phase.ROUND_GAP -> (gapEndAt - System.currentTimeMillis()).coerceAtLeast(0L)
            Phase.SPEECH -> (dur - pos).coerceAtLeast(0L)
            else -> 0L
        }
        _state.value = PlayState(
            phase = phase,
            round = round.coerceAtMost(c?.rounds ?: round),
            totalRounds = c?.rounds ?: 2,
            positionMs = pos,
            durationMs = dur,
            remainMs = remain,
            packName = p?.name ?: "",
            noiseName = noiseTrack?.name ?: "无",
            bookmarkLabel = bookmarks.getOrNull(bmIndex)?.label ?: "",
            isPlaying = !paused && phase != Phase.IDLE && phase != Phase.STOPPED,
            sessionElapsedMs = sessionElapsedMs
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
