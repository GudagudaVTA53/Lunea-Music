package com.nghenhac.app.playback.audio

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.nghenhac.app.data.settings.SpatialMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Chế độ Panoramic Sound hợp với chỗ đang phát, đổi theo khi cắm hoặc rút thiết bị. */
class AutoSpatial(context: Context, private val state: AudioState, scope: CoroutineScope) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val strong = Runtime.getRuntime().availableProcessors() >= 4 &&
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true

    private val _mode = MutableStateFlow(SpatialMode.WIDE)
    val mode: StateFlow<SpatialMode> = _mode.asStateFlow()

    private val _device = MutableStateFlow<AudioDeviceInfo?>(null)
    val device: StateFlow<AudioDeviceInfo?> = _device.asStateFlow()

    private val _headphone = MutableStateFlow("")

    /** Tên tai nghe đang nối, trống = loa. */
    val headphone: StateFlow<String> = _headphone.asStateFlow()

    init {
        refresh()
        audio?.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(devices: Array<out AudioDeviceInfo>) = refresh()

                override fun onAudioDevicesRemoved(devices: Array<out AudioDeviceInfo>) = refresh()
            },
            Handler(Looper.getMainLooper()),
        )
        scope.launch(Dispatchers.Main) { state.output.collect { refresh() } }
    }

    private fun refresh() {
        val device = state.output.value?.device ?: expected()
        _device.value = device
        _headphone.value = device?.takeIf { it.type in HEADPHONES }?.productName?.toString().orEmpty()
        _mode.value = if (device == null) SpatialMode.WIDE else bestFor(device.type, device.productName?.toString().orEmpty(), strong)
    }

    /** Chưa phát thì hỏi hệ thống nhạc sẽ ra đâu. */
    private fun expected(): AudioDeviceInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audio?.getAudioDevicesForAttributes(MUSIC)?.firstOrNull()
        } else {
            val all = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            all.firstOrNull { it.type in HEADPHONES } ?: all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        }
    }.getOrNull()

    companion object {
        internal val MUSIC = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        private val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
        )

        /** Android không cho biết thiết bị Bluetooth là loa hay tai nghe, nên đoán theo tên. */
        private val SPEAKER_NAME = Regex("speaker|sound ?bar|sound ?link|boom|party ?box|home ?pod|\\b(loa|tv|car|flip|charge|clip|xtreme|stanmore|acton|emberton)\\b", RegexOption.IGNORE_CASE)

        /** Panorama dựa vào tai nghe và tốn máy hơn. Loa thì Wide, loa đơn vẫn nghe đủ tiếng. */
        fun bestFor(type: Int, name: String, strong: Boolean): SpatialMode =
            if (strong && type in HEADPHONES && !SPEAKER_NAME.containsMatchIn(name)) SpatialMode.PANORAMA else SpatialMode.WIDE
    }
}
