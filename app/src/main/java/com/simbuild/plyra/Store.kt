package com.simbuild.plyra

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val uri: String,
    val name: String,
    val position: Long,
    val duration: Long,
    val audioTrack: Int,
    val subtitleTrack: Int
)

const val TRACK_UNSET = Int.MIN_VALUE

/** Small app-private store: playback history and settings. No media leaves the device. */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("plyra_prefs", Context.MODE_PRIVATE)

    fun history(): List<HistoryEntry> = try {
        val array = JSONArray(prefs.getString("history", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            HistoryEntry(
                o.getString("uri"), o.getString("name"), o.optLong("pos"), o.optLong("dur"),
                o.optInt("audio", TRACK_UNSET), o.optInt("spu", TRACK_UNSET)
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun entry(uri: String): HistoryEntry? = history().firstOrNull { it.uri == uri }

    fun save(entry: HistoryEntry) = write(listOf(entry) + history().filter { it.uri != entry.uri })

    fun remove(uri: String) = write(history().filter { it.uri != uri })

    fun clearHistory() = write(emptyList())

    /** Saved locally on this device; no account or cloud sync required. */
    fun bookmarks(): List<Pair<String, String>> = try {
        val array = JSONArray(prefs.getString("web_bookmarks", "[]"))
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            item.getString("url") to item.getString("title")
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun isBookmarked(url: String): Boolean = bookmarks().any { it.first == url }

    fun saveBookmark(url: String, title: String) {
        val updated = listOf(url to title) + bookmarks().filterNot { it.first == url }
        val array = JSONArray()
        updated.take(100).forEach { (savedUrl, savedTitle) ->
            array.put(JSONObject().put("url", savedUrl).put("title", savedTitle))
        }
        prefs.edit().putString("web_bookmarks", array.toString()).apply()
    }

    fun removeBookmark(url: String) {
        val array = JSONArray()
        bookmarks().filterNot { it.first == url }.forEach { (savedUrl, savedTitle) ->
            array.put(JSONObject().put("url", savedUrl).put("title", savedTitle))
        }
        prefs.edit().putString("web_bookmarks", array.toString()).apply()
    }

    private fun write(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.take(30).forEach {
            array.put(
                JSONObject().put("uri", it.uri).put("name", it.name).put("pos", it.position)
                    .put("dur", it.duration).put("audio", it.audioTrack).put("spu", it.subtitleTrack)
            )
        }
        prefs.edit().putString("history", array.toString()).apply()
    }

    var hardwareDecoding: Boolean
        get() = prefs.getBoolean("hw", true)
        set(v) = prefs.edit().putBoolean("hw", v).apply()
    var resume: Boolean
        get() = prefs.getBoolean("resume", true)
        set(v) = prefs.edit().putBoolean("resume", v).apply()
    var sort: Int // 0 newest, 1 name, 2 longest
        get() = prefs.getInt("sort", 0)
        set(v) = prefs.edit().putInt("sort", v).apply()
    var view: Int // Home videos: STYLE_LIST, STYLE_STACK or STYLE_GRID
        get() = prefs.getInt("view", STYLE_LIST)
        set(v) = prefs.edit().putInt("view", v).apply()
    var theme: String // one of Themes.all
        get() = prefs.getString("theme", "navy_blue") ?: "navy_blue"
        set(v) = prefs.edit().putString("theme", v).apply()
    var glass: Boolean // MuPlayer's "Liquid Glass" translucent surfaces
        get() = prefs.getBoolean("glass", true)
        set(v) = prefs.edit().putBoolean("glass", v).apply()
    var orientation: Int // index into the player's rotation menu
        get() = prefs.getInt("orientation", 0)
        set(v) = prefs.edit().putInt("orientation", v).apply()
    var repeat: Int // 0 off, 1 this file, 2 playlist
        get() = prefs.getInt("repeat", 0)
        set(v) = prefs.edit().putInt("repeat", v).apply()
    var eqOn: Boolean
        get() = prefs.getBoolean("eq_on", false)
        set(v) = prefs.edit().putBoolean("eq_on", v).apply()
    var eqPreset: Int // -1 means custom bands
        get() = prefs.getInt("eq_preset", 0)
        set(v) = prefs.edit().putInt("eq_preset", v).apply()
    /** Pre-amp followed by the band gains, in dB. */
    fun eqValues(): FloatArray =
        (prefs.getString("eq_values", "") ?: "").split(',').mapNotNull { it.toFloatOrNull() }.toFloatArray()
    fun setEqValues(values: FloatArray) = prefs.edit().putString("eq_values", values.joinToString(",")).apply()
    var adjBrightness: Float
        get() = prefs.getFloat("adj_brightness", 1f)
        set(v) = prefs.edit().putFloat("adj_brightness", v).apply()
    var adjContrast: Float
        get() = prefs.getFloat("adj_contrast", 1f)
        set(v) = prefs.edit().putFloat("adj_contrast", v).apply()
    var adjSaturation: Float
        get() = prefs.getFloat("adj_saturation", 1f)
        set(v) = prefs.edit().putFloat("adj_saturation", v).apply()
    var adjGamma: Float
        get() = prefs.getFloat("adj_gamma", 1f)
        set(v) = prefs.edit().putFloat("adj_gamma", v).apply()
    val adjustActive: Boolean
        get() = adjBrightness != 1f || adjContrast != 1f || adjSaturation != 1f || adjGamma != 1f
    var seekSeconds: Int
        get() = prefs.getInt("seek", 10)
        set(v) = prefs.edit().putInt("seek", v).apply()
    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()
    var scale: Int
        get() = prefs.getInt("scale", 0)
        set(v) = prefs.edit().putInt("scale", v).apply()
    var subtitleSize: Int
        get() = prefs.getInt("sub_size", 16)
        set(v) = prefs.edit().putInt("sub_size", v).apply()
    var subtitleColor: Int
        get() = prefs.getInt("sub_color", 0xFFFFFF)
        set(v) = prefs.edit().putInt("sub_color", v).apply()
    var subtitleBackground: Boolean
        get() = prefs.getBoolean("sub_bg", false)
        set(v) = prefs.edit().putBoolean("sub_bg", v).apply()
    var subtitleMargin: Int
        get() = prefs.getInt("sub_margin", 0)
        set(v) = prefs.edit().putInt("sub_margin", v).apply()
    var subtitleLanguage: String
        get() = prefs.getString("sub_lang", "en") ?: "en"
        set(v) = prefs.edit().putString("sub_lang", v).apply()
    var openSubtitlesKey: String
        get() = prefs.getString("os_key", "") ?: ""
        set(v) = prefs.edit().putString("os_key", v).apply()
}
