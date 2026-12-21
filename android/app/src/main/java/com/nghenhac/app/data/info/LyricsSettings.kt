package com.nghenhac.app.data.info

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Đang bật phiên âm, Vietsub hay không. Dùng chung cho nhạc trong máy và YTB, mặc định bật cả hai. */
class LyricsSettings(context: Context) {
    private val prefs = context.getSharedPreferences("lyrics", Context.MODE_PRIVATE)

    private val _extras = MutableStateFlow(read())
    val extras: StateFlow<Set<LyricsExtra>> = _extras.asStateFlow()

    fun reload() {
        _extras.value = read()
    }

    private fun read() = LyricsExtra.entries.filter { prefs.getBoolean(it.name, true) }.toSet()

    fun toggle(extra: LyricsExtra) {
        val now = extra !in _extras.value
        _extras.value = if (now) _extras.value + extra else _extras.value - extra
        prefs.edit { putBoolean(extra.name, now) }
    }
}
