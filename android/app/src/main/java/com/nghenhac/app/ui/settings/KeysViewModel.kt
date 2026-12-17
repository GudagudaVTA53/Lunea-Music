package com.nghenhac.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.ai.AiHub
import com.nghenhac.app.data.ai.AiVendor
import com.nghenhac.app.data.info.SourceKey
import com.nghenhac.app.data.info.SourceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Khóa của các nhà AI và các trang thông tin. Màn hình chỉ biết 4 ký tự cuối. */
class KeysViewModel(val hub: AiHub, val sources: SourceSettings) : ViewModel() {

    private val _aiTails = MutableStateFlow<Map<AiVendor, Map<Int, String>>>(emptyMap())
    val aiTails: StateFlow<Map<AiVendor, Map<Int, String>>> = _aiTails.asStateFlow()

    private val _sourceTails = MutableStateFlow<Map<SourceKey, String?>>(emptyMap())
    val sourceTails: StateFlow<Map<SourceKey, String?>> = _sourceTails.asStateFlow()

    init {
        viewModelScope.launch {
            AiVendor.entries.forEach { v -> readTails(v) }
            SourceKey.entries.forEach { k -> readTail(k) }
        }
    }

    private suspend fun readTails(vendor: AiVendor) {
        val tails = hub.tails(vendor)
        _aiTails.update { it + (vendor to tails) }
    }

    private suspend fun readTail(key: SourceKey) {
        val tail = sources.keys.getValue(key).tail()
        _sourceTails.update { it + (key to tail) }
    }

    fun saveAi(vendor: AiVendor, text: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val saved = hub.saveKey(vendor, text)
            if (saved) readTails(vendor)
            onResult(saved)
            if (saved) hub.check(vendor)
        }
    }

    fun clearAi(vendor: AiVendor, index: Int) {
        hub.clearKey(vendor, index)
        _aiTails.update { it + (vendor to it[vendor].orEmpty() - index) }
        viewModelScope.launch { hub.check(vendor) }
    }

    /** Mở màn hình AI thì tự xem các khóa còn dùng được không. */
    fun checkAll() = AiVendor.entries.forEach { vendor -> viewModelScope.launch { hub.check(vendor) } }

    fun checkAgain(vendor: AiVendor) {
        viewModelScope.launch { hub.check(vendor, again = true) }
    }

    fun saveSource(key: SourceKey, text: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val saved = sources.keys.getValue(key).save(text)
            if (saved) readTail(key)
            onResult(saved)
        }
    }

    fun clearSource(key: SourceKey) {
        sources.keys.getValue(key).clear()
        _sourceTails.update { it + (key to null) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = checkNotNull(this[APPLICATION_KEY]).appContainer
                KeysViewModel(container.aiHub, container.sourceSettings)
            }
        }
    }
}
