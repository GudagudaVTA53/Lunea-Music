package com.nghenhac.app

import android.app.Application
import java.io.File
import kotlin.concurrent.thread

/**
 * Điểm khởi động của app. Giữ [AppContainer] để mọi màn hình và service
 * dùng chung một database, một kho nhạc, một bộ cài đặt.
 */
class LuneaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Xóa ảnh nhân vật tự chọn mà phiên bản 0.1 để lại trong bộ nhớ riêng của app.
        // Làm ở luồng nền để không chậm lúc mở app.
        thread { File(filesDir, "mascot").takeIf { it.exists() }?.deleteRecursively() }
    }
}
