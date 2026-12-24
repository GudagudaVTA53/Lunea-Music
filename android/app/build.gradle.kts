plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    // Nhạc trong assets phải để nguyên, không nén, thì mới phát và đọc tag được.
    androidResources {
        noCompress += listOf("flac", "mp3", "m4a", "ogg", "opus", "wav")
    }

    namespace = "com.nghenhac.app"
    // Compose 1.13 đòi biên dịch với Android 17 bản cập nhật 1 (API 37.1) trở lên.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.nghenhac.app"
        minSdk = 26          // Android 8.0 trở lên
        targetSdk = 36
        versionCode = 10
        versionName = "1.7.1"
    }

    buildTypes {
        debug {
            // Bản cài lên máy thật: tắt chế độ gỡ lỗi để Android tối ưu mã, mở app nhanh và mượt hơn.
            isDebuggable = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Ký bằng khóa debug của máy build.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.merges += "META-INF/*.md" // hai gói của Kuromoji có file giấy phép trùng tên
    }
    buildFeatures {
        compose = true
    }
}

// Tên file APK để không dấu, vì chữ "é" trong tên file dễ gây lỗi trên Windows.
androidComponents {
    onVariants { variant ->
        val apkName = if (variant.buildType == "release") "Lunea.apk" else "Lunea-${variant.name}.apk"
        variant.outputs.forEach { it.outputFileName.set(apkName) }
    }
}

// Build bản release xong thì chép APK ra thư mục gốc của dự án.
val copyReleaseApk by tasks.registering {
    val apk = layout.buildDirectory.file("outputs/apk/release/Lunea.apk")
    val target = rootDir.resolveSibling("Lunea.apk")
    doLast { apk.get().asFile.copyTo(target, overwrite = true) }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(copyReleaseApk) }

ksp {
    // Lưu lược đồ database để sau này viết migration an toàn, không mất dữ liệu.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.inspector)
    implementation(libs.work.runtime)
    implementation(libs.guava)

    // Tab YTB
    implementation(libs.innertubex)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.client.encoding)
    implementation(libs.ktor.serialization.json)
    implementation(libs.kuromoji) // đọc chữ Hán trong lời Nhật khi không có mạng
    implementation(libs.material.color) // tính bảng màu từ một màu gốc
    implementation(libs.taglib)
    implementation(libs.jump3r) // Android không có sẵn bộ nén MP3

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
}
