package com.nghenhac.app.data.youtube

import com.nghenhac.app.data.info.SavedLyrics
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Nhớ lời và Vietsub của bài YouTube trong bộ nhớ đệm, để mở lại khỏi tốn lượt AI. */
class YouTubeLyricsStore(private val folder: File) {

    fun load(videoId: String): SavedLyrics? = try {
        val json = JSONObject(file(videoId).readText())
        fun text(key: String) = if (json.has(key)) json.getString(key) else null
        SavedLyrics(
            trackId = 0,
            source = json.getString("source"),
            content = json.getString("content"),
            translated = text("translated"),
            translatedBy = text("translatedBy"),
            romanized = text("romanized"),
            romanizedBy = text("romanizedBy"),
        )
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    fun save(videoId: String, lyrics: SavedLyrics) {
        // put với null là không ghi mục đó.
        val json = JSONObject()
            .put("source", lyrics.source).put("content", lyrics.content)
            .put("translated", lyrics.translated).put("translatedBy", lyrics.translatedBy)
            .put("romanized", lyrics.romanized).put("romanizedBy", lyrics.romanizedBy)
        try {
            folder.mkdirs()
            file(videoId).writeText(json.toString())
        } catch (_: IOException) {
            // Máy hết chỗ thì thôi, lần sau dịch lại.
        }
    }

    private fun file(videoId: String) = File(folder, "$videoId.json")
}
