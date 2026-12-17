package com.nghenhac.app.playback

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/** Trạng thái cuộc gọi mà app quan tâm. */
enum class CallState {
    NONE,

    /** Cuộc gọi SIM: đang đổ chuông hoặc đang nói chuyện. */
    PHONE,

    /** Cuộc gọi qua app (Zalo, Messenger...) hoặc voice chat. */
    APP,
}

/**
 * Theo dõi cuộc gọi để tự dừng nhạc. Cần thiết vì app KHÔNG giữ audio focus,
 * nên Android không tự báo cho app khi có cuộc gọi.
 *
 * - Android 12 trở lên: nghe thay đổi "chế độ âm thanh" của AudioManager. Không cần quyền gì,
 *   và bắt được cả cuộc gọi qua app.
 * - Android 8 đến 11: nghe trạng thái cuộc gọi SIM qua TelephonyManager (không cần quyền
 *   trên các bản này) và đọc chế độ âm thanh khi có thay đổi. Cuộc gọi qua app trên các bản
 *   này có thể không bắt được.
 *
 * Phải gọi [start] và [stop] trên luồng chính.
 */
class CallMonitor(
    context: Context,
    private val onCallStateChanged: (CallState) -> Unit,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val telephonyManager = appContext.getSystemService(TelephonyManager::class.java)

    private var modeListener: Any? = null // AudioManager.OnModeChangedListener trên API 31+
    private var phoneStateListener: PhoneStateListener? = null

    var current: CallState = CallState.NONE
        private set

    fun start() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startModeListener()
        } else {
            startPhoneStateListener()
        }
        update(stateFromMode(audioManager.mode))
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (modeListener as? AudioManager.OnModeChangedListener)
                ?.let { audioManager.removeOnModeChangedListener(it) }
        } else {
            @Suppress("DEPRECATION")
            phoneStateListener?.let { telephonyManager?.listen(it, PhoneStateListener.LISTEN_NONE) }
        }
        modeListener = null
        phoneStateListener = null
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun startModeListener() {
        val listener = AudioManager.OnModeChangedListener { mode -> update(stateFromMode(mode)) }
        audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(appContext), listener)
        modeListener = listener
    }

    @Suppress("DEPRECATION")
    private fun startPhoneStateListener() {
        val tm = telephonyManager ?: return
        val listener = object : PhoneStateListener() {
            @Deprecated("Chỉ dùng trên Android 11 trở xuống")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                val fromPhone =
                    if (state == TelephonyManager.CALL_STATE_IDLE) CallState.NONE else CallState.PHONE
                val fromMode = stateFromMode(audioManager.mode)
                update(if (fromPhone == CallState.PHONE) fromPhone else fromMode)
            }
        }
        try {
            tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            phoneStateListener = listener
        } catch (_: SecurityException) {
            // Một số ROM đòi quyền đọc trạng thái máy. Khi đó chỉ dựa vào chế độ âm thanh.
        }
    }

    private fun stateFromMode(mode: Int): CallState = when (mode) {
        AudioManager.MODE_RINGTONE,
        AudioManager.MODE_IN_CALL,
        AudioManager.MODE_CALL_SCREENING,
        AudioManager.MODE_CALL_REDIRECT -> CallState.PHONE

        AudioManager.MODE_IN_COMMUNICATION,
        AudioManager.MODE_COMMUNICATION_REDIRECT -> CallState.APP

        else -> CallState.NONE
    }

    private fun update(newState: CallState) {
        if (newState == current) return
        current = newState
        onCallStateChanged(newState)
    }
}
