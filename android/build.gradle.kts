// File build gốc: chỉ khai báo plugin, cấu hình thật nằm trong app/build.gradle.kts.
// AGP 9 đã có sẵn Kotlin, không cần plugin "org.jetbrains.kotlin.android".
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
