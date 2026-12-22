package com.zea.howwellsleep.data

import org.json.JSONArray
import org.json.JSONObject

/** 声音包：一条完整引导音轨 + 它自己的书签 */
data class SoundPack(
    val id: String,
    val name: String,
    /** "asset:voice/female_full.ogg" 或 "uri:content://..." */
    val source: String,
    val durationMs: Long,
    val isDefault: Boolean = false,
    val isBuiltin: Boolean = false,
    val scriptText: String = "",
    val bookmarks: List<Bookmark> = emptyList()
) {
    val isAsset: Boolean get() = source.startsWith("asset:")
    val assetPath: String get() = source.removePrefix("asset:")
    val uriString: String get() = source.removePrefix("uri:")
}

/** 书签：播到这个位置插入 silenceMs 的纯底噪静默 */
data class Bookmark(
    val positionMs: Long,
    val silenceMs: Long = 0L,
    val label: String = ""
)

/** 底噪；source 为 null 表示"无" */
data class NoiseTrack(
    val id: String,
    val name: String,
    val source: String? = null,
    val isBuiltin: Boolean = true,
    val defaultVolume: Float = 0.25f
) {
    val isNone: Boolean get() = source == null
    val isAsset: Boolean get() = source?.startsWith("asset:") == true
    val assetPath: String get() = source?.removePrefix("asset:") ?: ""
    val uriString: String get() = source?.removePrefix("uri:") ?: ""
}

/**
 * 一次播放流程的参数。
 * 时长靠「语速 + 每段停顿」来调节，引导音频默认只完整播一遍（rounds 保持 1）；
 * rounds 只在整个音频需要重复播放时才由用户手动调大。
 */
data class SessionConfig(
    val packId: String,
    val noiseId: String,
    val intervalMin: Int = 0,
    val rounds: Int = 1,
    val totalCapMin: Int = 40,
    val noiseVolume: Float = 0.25f,
    val fadeSec: Int = 30,
    val templateName: String = "标准",
    val voiceVolume: Float = 1f,
    /** 人声语速倍率：1.0 原速，0.85 更慢更舒缓，1.1 稍快 */
    val voiceSpeed: Float = 1f,
    /** 逐句（每个书签/段落）停顿的秒数，与书签自带的额外静默叠加 */
    val sentencePauseSec: Int = 0
)

/** 预计总时长（毫秒）：人声按语速折算 + 每个书签停顿 + 多轮间隔 + 淡出 */
fun SessionConfig.estimatedTotalMs(pack: SoundPack): Long {
    val speed = voiceSpeed.coerceIn(0.5f, 1.5f)
    val n = rounds.coerceAtLeast(1)
    val voiceMs = (pack.durationMs / speed).toLong()
    val pauseMs = pack.bookmarks.sumOf { it.silenceMs + sentencePauseSec.coerceAtLeast(0) * 1000L }
    val gap = intervalMin.coerceAtLeast(0) * 60_000L
    return n * (voiceMs + pauseMs) + (n - 1) * gap + fadeSec * 1000L
}

/** 播放阶段 */
enum class Phase { IDLE, SPEECH, BOOKMARK_GAP, ROUND_GAP, FADE, STOPPED, ERROR }

/** 播放器对外暴露的状态快照 */
data class PlayState(
    val phase: Phase = Phase.IDLE,
    val round: Int = 0,
    val totalRounds: Int = 2,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val remainMs: Long = 0L,
    val packName: String = "",
    val noiseName: String = "无",
    val bookmarkLabel: String = "",
    val isPlaying: Boolean = false,
    val sessionElapsedMs: Long = 0L,
    /** 人声轨此刻是否在出声 */
    val voiceActive: Boolean = false,
    /** 底噪轨此刻是否在出声 */
    val noiseActive: Boolean = false,
    /** 出错的是哪条轨："voice" / "noise" / "nextRound"；空表示无错误 */
    val errorTrack: String = "",
    /** 给人看的错误说明，空表示无错误 */
    val errorMessage: String = ""
)

/** 睡眠日志 */
data class SleepLog(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long,
    val activeMs: Long,
    val completed: Boolean,
    val packName: String,
    val noiseName: String,
    val intervalMin: Int,
    val manual: Boolean = false,
    val note: String = ""
)

// ---------- JSON 序列化 ----------

object Json {
    fun packToJson(p: SoundPack): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("source", p.source)
        put("durationMs", p.durationMs)
        put("isDefault", p.isDefault)
        put("isBuiltin", p.isBuiltin)
        put("scriptText", p.scriptText)
        put("bookmarks", bookmarksToJson(p.bookmarks))
    }

    fun packFromJson(o: JSONObject): SoundPack = SoundPack(
        id = o.optString("id"),
        name = o.optString("name"),
        source = o.optString("source"),
        durationMs = o.optLong("durationMs"),
        isDefault = o.optBoolean("isDefault"),
        isBuiltin = o.optBoolean("isBuiltin"),
        scriptText = o.optString("scriptText"),
        bookmarks = bookmarksFromJson(o.optJSONArray("bookmarks"))
    )

    fun bookmarksToJson(list: List<Bookmark>): JSONArray = JSONArray().apply {
        list.forEach { b ->
            put(JSONObject().apply {
                put("positionMs", b.positionMs)
                put("silenceMs", b.silenceMs)
                put("label", b.label)
            })
        }
    }

    fun bookmarksFromJson(a: JSONArray?): List<Bookmark> {
        if (a == null) return emptyList()
        val out = ArrayList<Bookmark>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(
                Bookmark(
                    positionMs = o.optLong("positionMs"),
                    silenceMs = o.optLong("silenceMs"),
                    label = o.optString("label")
                )
            )
        }
        return out.sortedBy { it.positionMs }
    }

    fun noiseToJson(n: NoiseTrack): JSONObject = JSONObject().apply {
        put("id", n.id)
        put("name", n.name)
        put("source", n.source ?: JSONObject.NULL)
        put("isBuiltin", n.isBuiltin)
        put("defaultVolume", n.defaultVolume.toDouble())
    }

    fun noiseFromJson(o: JSONObject): NoiseTrack = NoiseTrack(
        id = o.optString("id"),
        name = o.optString("name"),
        source = if (o.isNull("source")) null else o.optString("source"),
        isBuiltin = o.optBoolean("isBuiltin", true),
        defaultVolume = o.optDouble("defaultVolume", 0.25).toFloat()
    )

    fun logToJson(l: SleepLog): JSONObject = JSONObject().apply {
        put("id", l.id)
        put("startedAt", l.startedAt)
        put("endedAt", l.endedAt)
        put("activeMs", l.activeMs)
        put("completed", l.completed)
        put("packName", l.packName)
        put("noiseName", l.noiseName)
        put("intervalMin", l.intervalMin)
        put("manual", l.manual)
        put("note", l.note)
    }

    fun logFromJson(o: JSONObject): SleepLog = SleepLog(
        id = o.optLong("id"),
        startedAt = o.optLong("startedAt"),
        endedAt = o.optLong("endedAt"),
        activeMs = o.optLong("activeMs"),
        completed = o.optBoolean("completed"),
        packName = o.optString("packName"),
        noiseName = o.optString("noiseName"),
        intervalMin = o.optInt("intervalMin"),
        manual = o.optBoolean("manual"),
        note = o.optString("note")
    )
}
