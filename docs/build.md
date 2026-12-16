# Build từ mã nguồn

1. Cài [Android Studio](https://developer.android.com/studio) bản mới nhất. Android SDK và JDK được tải kèm.
2. Mở thư mục `android` (không phải thư mục gốc của dự án), chờ tải xong thư viện.
   Nếu báo thiếu Android SDK Platform 37 thì bấm **Install**.
3. Trên điện thoại, bật **Gỡ lỗi USB** trong Tùy chọn nhà phát triển rồi cắm vào máy tính.
4. Chọn điện thoại ở thanh công cụ, bấm **Run**.

Build APK bằng dòng lệnh, chạy trong thư mục `android`:

```
gradlew.bat assembleRelease
```

File `Lunea.apk` nằm ở `android/app/build/outputs/apk/release` và được chép ra thư mục gốc của dự án.

Nhạc bị tắt khi khóa máy lâu: xem [huong-dan-pin-theo-hang-may.md](huong-dan-pin-theo-hang-may.md).
