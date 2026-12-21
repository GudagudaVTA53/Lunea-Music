# Room, Media3 và Compose đã tự kèm luật giữ class cần thiết.
# Thêm luật riêng của app vào đây khi cần.

# Ktor (tab YTB) nhắc tới vài lớp chỉ có trên máy tính, app không dùng.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
-dontwarn org.slf4j.impl.StaticLoggerBinder
-dontwarn kotlin.reflect.full.KCallables
-dontwarn kotlin.reflect.full.KClasses
-dontwarn kotlin.reflect.full.KClassifiers
-dontwarn kotlin.reflect.jvm.ReflectJvmMapping

# Kuromoji tìm file từ điển theo tên lớp nên không được đổi tên.
-keepnames class com.atilika.kuromoji.**
-keep class com.kyant.taglib.** { *; }
