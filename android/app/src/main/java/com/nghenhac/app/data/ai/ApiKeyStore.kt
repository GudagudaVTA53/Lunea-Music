package com.nghenhac.app.data.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cất một khóa của người dùng, mỗi khóa một file riêng [fileName]. Khóa được mã hóa AES/GCM, chìa giải mã nằm trong Android Keystore
 * nên chép file cài đặt sang máy khác cũng không đọc được.
 * Không ghi khóa ra log, màn hình chỉ hiện 4 ký tự cuối.
 */
class ApiKeyStore(
    context: Context,
    fileName: String,
    /** Mặc định chỉ nhận một khóa, không khoảng trắng hay xuống dòng. */
    private val isValid: (String) -> Boolean = { key -> key.length in 20..300 && key.all { it.code in 33..126 } },
) {

    private val prefs = context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)

    private val _hasKey = MutableStateFlow(prefs.contains(KEY_DATA))
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    /** @return false nếu chuỗi dán vào không giống một khóa, hoặc máy không mã hóa được. */
    suspend fun save(raw: String): Boolean = withContext(Dispatchers.IO) {
        val key = raw.trim()
        if (!isValid(key)) return@withContext false
        val saved = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val data = cipher.doFinal(key.toByteArray())
            prefs.edit {
                putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                putString(KEY_DATA, Base64.encodeToString(data, Base64.NO_WRAP))
            }
        }.isSuccess
        _hasKey.value = prefs.contains(KEY_DATA)
        saved
    }

    /** null nếu chưa có khóa hoặc không giải mã được (khi đó cần dán lại). */
    suspend fun load(): String? = withContext(Dispatchers.IO) {
        val iv = prefs.getString(KEY_IV, null) ?: return@withContext null
        val data = prefs.getString(KEY_DATA, null) ?: return@withContext null
        val key = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)),
            )
            String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)))
        }.getOrNull()
        if (key == null) clear()
        key
    }

    /** 4 ký tự cuối, đủ để nhận ra đang dùng khóa nào. */
    suspend fun tail(): String? = load()?.takeLast(4)

    fun clear() {
        prefs.edit { clear() }
        _hasKey.value = false
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "nghe_nhac_ai_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_IV = "iv"
        const val KEY_DATA = "data"
    }
}
