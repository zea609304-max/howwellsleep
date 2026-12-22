package com.zea.howwellsleep.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量本地存储：SharedPreferences 存 JSON。
 * 内置素材（assets/manifest.json）只读，用户的导入与改动单独存一份。
 */
object Store {

    private const val SP = "howwell"
    private lateinit var sp: android.content.SharedPreferences

    private var _packs: MutableList<SoundPack> = mutableListOf()
    private var _noise: MutableList<NoiseTrack> = mutableListOf()
    private var _logs: MutableList<SleepLog> = mutableListOf()

    val packs: List<SoundPack> get() = _packs
    val noiseList: List<NoiseTrack> get() = _noise
    val logs: List<SleepLog> get() = _logs

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)
        loadBuiltin(context)
        loadUserAudio()
        loadLogs()
    }

    // ---------- 内置素材 ----------

    private fun loadBuiltin(context: Context) {
        val raw = context.assets.open("manifest.json").bufferedReader().use { it.readText() }
        val root = JSONObject(raw)

        val packArr = root.optJSONArray("packs") ?: JSONArray()
        for (i in 0 until packArr.length()) {
            val o = packArr.getJSONObject(i)
            val bms = ArrayList<Bookmark>()
            val bmArr = o.optJSONArray("bookmarks") ?: JSONArray()
            for (j in 0 until bmArr.length()) {
                val b = bmArr.getJSONObject(j)
                bms.add(
                    Bookmark(
                        positionMs = b.optLong("positionMs"),
                        silenceMs = b.optLong("silenceMs"),
                        label = b.optString("label")
                    )
                )
            }
            _packs.add(
                SoundPack(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    source = "asset:" + o.optString("file"),
                    durationMs = o.optLong("durationMs"),
                    isDefault = o.optBoolean("isDefault"),
                    isBuiltin = true,
                    scriptText = "",
                    bookmarks = bms
                )
            )
        }

        val noiseArr = root.optJSONArray("noise") ?: JSONArray()
        for (i in 0 until noiseArr.length()) {
            val o = noiseArr.getJSONObject(i)
            val file = if (o.isNull("file")) null else o.optString("file")
            _noise.add(
                NoiseTrack(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    source = if (file.isNullOrEmpty()) null else "asset:$file",
                    isBuiltin = true,
                    defaultVolume = o.optDouble("defaultVolume", 0.25).toFloat()
                )
            )
        }
    }

    // ---------- 用户导入 ----------

    private fun loadUserAudio() {
        sp.getString("user_packs", null)?.let { s ->
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val p = Json.packFromJson(arr.getJSONObject(i))
                _packs.add(p)
            }
        }
        sp.getString("user_noise", null)?.let { s ->
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                _noise.add(Json.noiseFromJson(arr.getJSONObject(i)))
            }
        }
    }

    private fun saveUserPacks() {
        val arr = JSONArray()
        _packs.filter { !it.isBuiltin }.forEach { arr.put(Json.packToJson(it)) }
        sp.edit().putString("user_packs", arr.toString()).apply()
    }

    private fun saveUserNoise() {
        val arr = JSONArray()
        _noise.filter { !it.isBuiltin }.forEach { arr.put(Json.noiseToJson(it)) }
        sp.edit().putString("user_noise", arr.toString()).apply()
    }

    // ---------- 声音包操作 ----------

    fun getPack(id: String): SoundPack? = _packs.firstOrNull { it.id == id }

    fun defaultPack(): SoundPack = _packs.firstOrNull { it.isDefault } ?: _packs.first()

    fun upsertPack(p: SoundPack) {
        val i = _packs.indexOfFirst { it.id == p.id }
        if (i >= 0) _packs[i] = p else _packs.add(p)
        if (p.isDefault) {
            for (k in _packs.indices) _packs[k] = _packs[k].copy(isDefault = _packs[k].id == p.id)
        }
        saveUserPacks()
        persistBookmarkOverrides()
    }

    fun deletePack(id: String) {
        _packs.removeAll { it.id == id && !it.isBuiltin }
        saveUserPacks()
    }

    /** 内置包的书签改动记到单独 key，重启不丢 */
    fun updateBookmarks(packId: String, list: List<Bookmark>) {
        val i = _packs.indexOfFirst { it.id == packId }
        if (i < 0) return
        _packs[i] = _packs[i].copy(bookmarks = list.sortedBy { it.positionMs })
        persistBookmarkOverrides()
    }

    private fun persistBookmarkOverrides() {
        val root = JSONObject()
        _packs.filter { it.isBuiltin }.forEach { root.put(it.id, Json.bookmarksToJson(it.bookmarks)) }
        sp.edit().putString("bookmark_overrides", root.toString()).apply()
        applyBookmarkOverrides()
    }

    private fun applyBookmarkOverrides() {
        val s = sp.getString("bookmark_overrides", null) ?: return
        val root = JSONObject(s)
        for (i in _packs.indices) {
            val id = _packs[i].id
            if (root.has(id)) {
                _packs[i] = _packs[i].copy(bookmarks = Json.bookmarksFromJson(root.optJSONArray(id)))
            }
        }
    }

    // ---------- 底噪 ----------

    fun getNoise(id: String): NoiseTrack? = _noise.firstOrNull { it.id == id }

    fun addNoise(n: NoiseTrack) {
        _noise.add(n)
        saveUserNoise()
    }

    fun deleteNoise(id: String) {
        _noise.removeAll { it.id == id && !it.isBuiltin }
        saveUserNoise()
    }

    // ---------- 流程参数 ----------

    /** 配置模型版本：2 = 时长由语速 + 每段停顿决定，默认单遍播放 */
    private const val CONFIG_MODEL = 2

    /**
     * 从旧版（v1.2/v1.3）升级：旧模板曾用「循环轮数 2~3 轮」来凑时长，
     * 导致整段音频重复播放。这里一次性把这些存储值纠正为单遍 + 语速/停顿模型。
     */
    private fun migrateConfigIfNeeded() {
        if (sp.getInt("cfg_model_v", 1) >= CONFIG_MODEL) return
        val tpl = sp.getString("cfg_template", "标准") ?: "标准"
        val preset = templateConfig(tpl)
        val speed = if (tpl == "自定义") 1f else preset.voiceSpeed
        val pause = if (tpl == "自定义") 0 else preset.sentencePauseSec
        sp.edit()
            .putInt("cfg_rounds", 1)
            .putInt("cfg_interval", 0)
            .putFloat("cfg_speed", speed)
            .putInt("cfg_pause", pause)
            .putInt("cfg_model_v", CONFIG_MODEL)
            .apply()
    }

    /** v1.5 起去掉「极简」模板：旧的极简配置自动切回「标准」 */
    private fun migrateRemovedTemplate() {
        if (sp.getString("cfg_template", "标准") != "极简") return
        val s = templateConfig("标准")
        sp.edit()
            .putString("cfg_template", s.templateName)
            .putFloat("cfg_speed", s.voiceSpeed)
            .putInt("cfg_pause", s.sentencePauseSec)
            .putInt("cfg_rounds", 1)
            .putInt("cfg_interval", 0)
            .putInt("cfg_cap", s.totalCapMin)
            .putInt("cfg_fade", s.fadeSec)
            .apply()
    }

    fun loadConfig(): SessionConfig {
        migrateConfigIfNeeded()
        migrateRemovedTemplate()
        val defPack = defaultPack()
        return SessionConfig(
            packId = sp.getString("cfg_pack", defPack.id) ?: defPack.id,
            noiseId = sp.getString("cfg_noise", "brown") ?: "brown",
            intervalMin = sp.getInt("cfg_interval", 0),
            rounds = sp.getInt("cfg_rounds", 1),
            totalCapMin = sp.getInt("cfg_cap", 40),
            noiseVolume = sp.getFloat("cfg_noise_vol", 0.25f),
            fadeSec = sp.getInt("cfg_fade", 30),
            templateName = sp.getString("cfg_template", "标准") ?: "标准",
            voiceVolume = sp.getFloat("cfg_voice_vol", 1f),
            voiceSpeed = sp.getFloat("cfg_speed", 1f),
            sentencePauseSec = sp.getInt("cfg_pause", 0)
        )
    }

    fun saveConfig(c: SessionConfig) {
        sp.edit()
            .putString("cfg_pack", c.packId)
            .putString("cfg_noise", c.noiseId)
            .putInt("cfg_interval", c.intervalMin)
            .putInt("cfg_rounds", c.rounds)
            .putInt("cfg_cap", c.totalCapMin)
            .putFloat("cfg_noise_vol", c.noiseVolume)
            .putInt("cfg_fade", c.fadeSec)
            .putString("cfg_template", c.templateName)
            .putFloat("cfg_voice_vol", c.voiceVolume)
            .putFloat("cfg_speed", c.voiceSpeed)
            .putInt("cfg_pause", c.sentencePauseSec)
            .putInt("cfg_model_v", CONFIG_MODEL)
            .apply()
    }

    /**
     * 预设模板：只调语速和逐句停顿，引导音频始终只播一遍。
     * - 标准：原速，每段停 4 秒，约 12 分钟
     * - 长版：0.85x 慢读，每段停 15 秒，约 16 分钟
     * - 超长版：0.95x 几乎原速，主要靠每段停 2 分钟拉长到约 30 分钟
     */
    fun templateConfig(name: String): SessionConfig = when (name) {
        "长版" -> SessionConfig(
            "", "", intervalMin = 0, rounds = 1, totalCapMin = 40,
            noiseVolume = 0.22f, fadeSec = 45, templateName = "长版",
            voiceSpeed = 0.85f, sentencePauseSec = 15
        )
        "超长版" -> SessionConfig(
            "", "", intervalMin = 0, rounds = 1, totalCapMin = 45,
            noiseVolume = 0.25f, fadeSec = 30, templateName = "超长版",
            voiceSpeed = 0.95f, sentencePauseSec = 120
        )
        else -> SessionConfig(
            "", "", intervalMin = 0, rounds = 1, totalCapMin = 40,
            noiseVolume = 0.25f, fadeSec = 30, templateName = "标准",
            voiceSpeed = 1f, sentencePauseSec = 4
        )
    }

    /** 预设模板：保留用户已选的人声、底噪与音量 */
    fun applyTemplate(name: String): SessionConfig {
        val c = templateConfig(name)
        val cur = loadConfig()
        return c.copy(
            packId = cur.packId,
            noiseId = cur.noiseId,
            voiceVolume = cur.voiceVolume,
            noiseVolume = cur.noiseVolume
        )
    }

    // ---------- 开始前提醒 ----------

    fun preflightEnabled(): Boolean = sp.getBoolean("preflight_enabled", true)

    fun setPreflightEnabled(v: Boolean) = sp.edit().putBoolean("preflight_enabled", v).apply()

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

    fun shouldShowPreflight(): Boolean {
        if (!preflightEnabled()) return false
        return sp.getString("preflight_date", "") != today()
    }

    fun markPreflightShown() = sp.edit().putString("preflight_date", today()).apply()

    fun clearPreflightDate() = sp.edit().remove("preflight_date").apply()

    // ---------- 日志 ----------

    private fun loadLogs() {
        val s = sp.getString("logs", null) ?: return
        val arr = JSONArray(s)
        for (i in 0 until arr.length()) {
            _logs.add(Json.logFromJson(arr.getJSONObject(i)))
        }
        _logs.sortByDescending { it.startedAt }
    }

    fun addLog(l: SleepLog) {
        _logs.add(0, l)
        if (_logs.size > 500) _logs.removeAt(_logs.lastIndex)
        saveLogs()
    }

    fun deleteLog(id: Long) {
        _logs.removeAll { it.id == id }
        saveLogs()
    }

    private fun saveLogs() {
        val arr = JSONArray()
        _logs.forEach { arr.put(Json.logToJson(it)) }
        sp.edit().putString("logs", arr.toString()).apply()
    }

    fun exportCsv(): String {
        val sb = StringBuilder("日期,开始,结束,有效时长(分),是否完整,声音包,底噪,轮间间隔(分),备注\n")
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        _logs.sortedBy { it.startedAt }.forEach { l ->
            sb.append(df.format(Date(l.startedAt))).append(',')
                .append(df.format(Date(l.startedAt))).append(',')
                .append(df.format(Date(l.endedAt))).append(',')
                .append(l.activeMs / 60000).append(',')
                .append(if (l.completed) "是" else "否").append(',')
                .append(l.packName).append(',')
                .append(l.noiseName).append(',')
                .append(l.intervalMin).append(',')
                .append(l.note.replace(",", " ")).append('\n')
        }
        return sb.toString()
    }

    /** 连续天数 */
    fun streakDays(): Int {
        if (_logs.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        val days = _logs.map { fmt.format(Date(it.startedAt)) }.toSortedSet(compareByDescending { it })
        val cal = java.util.Calendar.getInstance()
        var streak = 0
        while (true) {
            val d = fmt.format(cal.time)
            if (days.contains(d)) {
                streak++
                cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
            } else break
        }
        return streak
    }
}
