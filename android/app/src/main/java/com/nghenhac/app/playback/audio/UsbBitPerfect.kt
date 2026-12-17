package com.nghenhac.app.playback.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.C

/** Máy và DAC đang cắm có dùng được bit-perfect không. */
enum class BitPerfectSupport { OLD_ANDROID, NO_DAC, DAC_UNSUPPORTED, READY }

fun bitPerfectSupport(context: Context): BitPerfectSupport {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return BitPerfectSupport.OLD_ANDROID
    val device = usbDac(context) ?: return BitPerfectSupport.NO_DAC
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return BitPerfectSupport.READY
    return if (UsbBitPerfect(context).modes(device).isEmpty()) BitPerfectSupport.DAC_UNSUPPORTED else BitPerfectSupport.READY
}

/**
 * Android 10-13 chưa có bit-perfect thật: app chỉ gửi thẳng tới DAC đúng tần số của file, không sửa gì.
 * Hệ thống vẫn có thể đổi mẫu ở giữa mà app không biết được.
 */
internal val ONLY_NEAR_BIT_PERFECT = Build.VERSION.SDK_INT in Build.VERSION_CODES.Q until Build.VERSION_CODES.UPSIDE_DOWN_CAKE

/** DAC USB đang cắm. */
internal fun usbDac(context: Context): AudioDeviceInfo? =
    context.getSystemService(AudioManager::class.java)
        ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.isUsb() }

internal fun AudioDeviceInfo.isUsb(): Boolean =
    type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET

/** Xin hệ thống mở DAC USB đúng định dạng của bài, không trộn với tiếng khác (Android 14+). */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal class UsbBitPerfect(context: Context) {

    private val audio = checkNotNull(context.getSystemService(AudioManager::class.java))
    private var requestedOn: AudioDeviceInfo? = null

    fun modes(device: AudioDeviceInfo): List<AudioMixerAttributes> = runCatching {
        audio.getSupportedMixerAttributes(device)
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
    }.getOrDefault(emptyList())

    /** @return kiểu mẫu phải gửi cho DAC, null = không bit-perfect được với bài này. */
    fun request(sampleRate: Int, channelMask: Int, sourceEncoding: Int): Int? {
        val device = runCatching { audio.getAudioDevicesForAttributes(MUSIC) }.getOrNull()?.firstOrNull { it.isUsb() }
        val fitting = device?.let(::modes).orEmpty()
            .filter { it.format.sampleRate == sampleRate && it.format.channelMask == channelMask }
        val order = if (sourceEncoding == C.ENCODING_PCM_16BIT) FOR_16BIT else FOR_FLOAT
        val mode = order.firstNotNullOfOrNull { encoding -> fitting.firstOrNull { it.format.encoding == encoding } }
        if (device == null || mode == null ||
            !runCatching { audio.setPreferredMixerAttributes(MUSIC, device, mode) }.getOrDefault(false)
        ) {
            clear()
            return null
        }
        requestedOn = device
        return mode.format.encoding
    }

    /** Trả DAC về cách phát bình thường, để app khác dùng được. */
    fun clear() {
        val device = requestedOn ?: return
        requestedOn = null
        runCatching { audio.clearPreferredMixerAttributes(MUSIC, device) }
    }

    private companion object {
        val MUSIC: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        // Giá trị C.ENCODING_PCM_* trùng với AudioFormat.ENCODING_PCM_*.
        val FOR_16BIT = listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT)
        val FOR_FLOAT = listOf(C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_16BIT)
    }
}
