# Ghi chú kỹ thuật

## Phiên bản
Android Gradle Plugin 9.5.3, Gradle 9.6.0, Kotlin 2.4.20 (Compose compiler plugin), KSP 2.3.15,
Media3 1.11.1, Room 2.8.5, Compose UI 1.13.1, Material3 1.5.0, compileSdk 37.1, targetSdk 36, minSdk 26 (Android 8.0).
Danh sách đầy đủ: `android/gradle/libs.versions.toml`.

## Phát nhạc
- **Không giữ audio focus** (`handleAudioFocus = false`) ở chế độ mặc định: game hay thông báo không làm nhạc dừng.
- **Phát hiện cuộc gọi không cần quyền gọi điện**: Android 12+ dùng chế độ âm thanh của hệ thống
  (`AudioManager.OnModeChangedListener`), bắt được cả cuộc gọi SIM lẫn Zalo/Messenger. Android 8-11 dùng trạng thái cuộc gọi SIM.
- **Rút tai nghe / ngắt Bluetooth**: ExoPlayer tự dừng qua sự kiện "audio becoming noisy", không phụ thuộc audio focus.
- **Quét nhạc qua MediaStore** thay vì tự duyệt thư mục: nhanh, đúng chuẩn Android, không cần quyền "quản lý mọi file".
- **Ảnh bìa nhúng** trong file được Media3 tự đọc và hiện ở thông báo, màn hình khóa.
- Android 17 thắt chặt phát âm thanh nền: app phải chạy foreground service khi phát nền. `MediaSessionService` của Media3 đã lo việc này
  (nguồn: https://developer.android.com/about/versions/17/changes/bg-audio).

## Giao diện, widget, video
- Bố cục học theo các app nghe nhạc phổ biến (thanh điều hướng dưới, thanh phát nhỏ nổi, trình phát toàn màn hình) nhưng dùng màu và icon riêng.
- Ảnh bìa: Android 10+ dùng ảnh thu nhỏ của hệ thống, Android 8-9 tự đọc ảnh trong file. Giữ trong bộ nhớ đệm.
- Widget dùng RemoteViews thường, không thêm thư viện. Màu widget theo chế độ sáng/tối của máy, không theo cài đặt trong app.
- Widget chỉ điều khiển được khi app còn hàng chờ nhạc. Máy tắt app thì widget về "Chưa phát bài nào", chạm để mở app.
- Video: chỉ xem file có sẵn trong máy, dùng trình phát riêng (media3-ui PlayerView), không đưa vào hàng chờ nhạc.

## Kiểu giao diện
- 2 kiểu: Tối giản, Femme. Đi cùng chế độ Sáng / Tối / Theo máy. Máy đang lưu kiểu cũ (Fumo, Teto, Miku, Kaito) thì tự về Tối giản.
- Femme có: màu nhân vật, ký tự bay ở nền, Femme hoạt hình ở đầu Thư viện và cạnh đĩa than, khung đầu Thư viện hiện ảnh bìa bài đang phát. Tắt hiệu ứng được trong Cài đặt → Hiệu ứng.
- Hoạt cảnh Femme: `FemmeAnimations.kt` là danh sách (kèm mức mạnh 1 đến 4 và điểm giữa người), `FemmeSlot` là từng lúc trong app kèm danh sách mặc định. Mỗi lúc gán được nhiều cái ở Cài đặt → Hoạt cảnh Femme, lưu trong `appearance_settings` (khóa `femme_*`, các id cách nhau bằng dấu phẩy). Ngoài lúc đang phát, mỗi lần lấy ngẫu nhiên một cái, tránh cái vừa hiện (`FemmePicker`).
- Điệu nhảy khi phát: `MusicMeter` đo độ to của mẫu âm thanh ngay trong `GainAudioSink` (chỉ đọc, không cần quyền, chỉ đo khi Femme đang hiện). `DanceDirector` chọn động tác sau: nhạc dồn lên thì mạnh dần, lắng xuống thì nhẹ dần, mỗi lần một mức. Mức 4 (Bóng đen nhảy múa) chỉ ở đỉnh, cách nhau ít nhất 30 giây. Tốc độ theo BPM, lệch tối đa 25%.
- Khung tranh (nhóm FRAME) hiện đè lên ảnh bìa ở trình phát lớn, chỗ khác thì hiện thay Femme.
- Widget: tối đa 36 khung. Khi phát thì ghép sẵn vài động tác nhẹ, mạnh rồi dịu, không chạy theo nhạc trực tiếp được.
- Mở app: Android 12+ luôn chèn màn hình mở app, ở đây chỉ còn nền trơn cùng màu giao diện (`values-v31/themes.xml`, `MainActivity.matchLaunchScreen`).
- Bản debug tắt `isDebuggable` để mở app nhanh hơn. Cần gỡ lỗi trong Android Studio thì tạm bật lại trong `build.gradle.kts`.
- Nguồn ảnh Femme: [nguon-anh.md](nguon-anh.md).

## AI và chạy nhiều luồng
- Các nhà AI được gọi bằng HttpURLConnection qua `AiHub`, không thêm thư viện. Tên model mặc định nằm ở `AiVendor`. Gemini dùng `responseFormat` vì `responseSchema` đã bị Google đánh dấu lỗi thời.
- Database bản 3: thêm cột nhãn AI, tên phiên âm, bộ nhạc vào `track_labels`. Bản 4: thêm cột Vocaloid. Nhãn cũ giữ nguyên.
- Nhãn luôn ghi qua `TrackLabelDao.editAll` (đọc, sửa, ghi trong một giao dịch) vì nghe thử, AI và người dùng có thể sửa cùng lúc.
- Chạy song song: nghe thử 2-4 bài, đọc ảnh bìa 4 ảnh, gửi AI 2 lượt. Quét thư viện vẫn một luồng vì chỉ là một câu hỏi tới MediaStore, không mở từng file.

## Chọn nhạc, album phim, sắp xếp
- Quét cả máy thì bỏ nhạc chuông, báo thức, thông báo, ghi âm và file dưới 30 giây. Bài bị đánh dấu nhạc chuông nhưng dài từ 90 giây vẫn giữ. Luật nằm ở `MediaStoreScanner`.
- Bỏ nhạc trong game (`GameFolders`, tắt được ở Cài đặt → Thư mục nhạc): `Android/data`, `Android/obb`, thư mục ẩn, thư mục có `.nomedia`, thư mục tên JoiPlay, tên gói của FGO, HoYoverse, Uma Musume, thư mục `cache`, `assets`, `files/sound`, `files/audio` ngoài Music và Download, và file đuôi acb, awb, usm, cpk, bank, wem, pck. Thư mục game RPG Maker, Ren'Py, Unity, Godot, Kirikiri nhận bằng file đặc trưng, bỏ từ thư mục gốc của game.
- Nhạc nền game đã bị chép ra ngoài: bỏ thư mục có từ 5 bài, không bài nào có thẻ nghệ sĩ hay album, quá nửa tên kiểu "Battle4", "bgm_01". Ở thư mục chung (Download...) chỉ bỏ đúng bài có tên đó. Không áp cho thư mục tự chọn và `Music/Album`.
- Android 10 trở lên giới hạn việc xem file của app khác, nên game lạ có thể còn sót. Khi đó dùng "Bỏ qua thư mục". Tự thêm đúng thư mục game thì vẫn lấy nhạc trong đó. Bài bị bỏ vẫn giữ nhãn và lượt nghe.
- Cài đặt → Thư mục nhạc: chọn thư mục chỉ lấy nhạc từ đó, hoặc thư mục bỏ qua. Android 11+ không cho chọn thư mục gốc của máy và thư mục Download. Video không theo cài đặt này.
- Ẩn một bài: giữ lâu vào bài. Hiện lại ở Cài đặt → Bài đã ẩn. File không bị xóa.
- Video gộp thành album theo thư mục và tên phim, xếp theo số tập, nhớ chỗ xem dở. Đổi tên album chỉ đổi trong app.
- Lượt nghe tính khi phát được 30 giây hoặc nửa bài. "Mới thêm" dùng ngày sửa file.
- Database bản 5: thêm lượt nghe, bài ẩn, dữ liệu video. Nhãn cũ giữ nguyên.
- Âm thanh: xem [am-thanh.md](am-thanh.md).

## Lời, thông tin, ảnh bìa
- Cách tìm và các nguồn: xem [nguon-thong-tin.md](nguon-thong-tin.md).
- Database bản 6: thêm bảng `lyrics`, `track_info`, `artwork_override` và cột `ai_by`. Dữ liệu cũ giữ nguyên.
- Danh sách bài tính một lần rồi chia cho mọi màn hình (`shareLatest`). Quét lại chỉ ghi bài mới hoặc vừa đổi.
- Bản `release` đã nén mã (R8) và bỏ tài nguyên thừa, ký cùng khóa với bản `debug` nên cài đè lên nhau được.

## Danh sách và lưới ảnh bìa
- Mọi danh sách bài dùng chung `ui/library/SongGrid.kt`. Dạng danh sách là lưới một cột. Tiêu đề, nút phải đặt trong `wide { }`.
- Lựa chọn lưu ở `AppearanceSettings`, màn hình đọc qua `LocalListLook`.

## Tab YTB
- Nguồn và giấy phép: [giay-phep/metrolist.md](giay-phep/metrolist.md).
- Gọi YouTube Music bằng thư viện InnerTubeX, ghim theo commit. YouTube đổi cách chạy thì tab này có thể hỏng, khi đó nâng `innertubex` trong `libs.versions.toml` trước.
- Bài YouTube vào chung hàng chờ với nhạc máy, địa chỉ `ytb:MÃ`. `YouTubeDataSource` đổi mã thành địa chỉ thật lúc phát, vì địa chỉ chỉ sống vài giờ. Tải từng khúc, vì xin cả file một lần thì YouTube nhả rất chậm.
- Lấy địa chỉ phát qua 3 nguồn, nguồn trước hỏng mới sang nguồn sau. Phiên này không kèm tài khoản, tài khoản chỉ dùng cho trang chủ, thư viện và nút Thích.
- Đăng nhập trên trang của Google trong app. App chỉ giữ cookie phiên, mã hóa bằng khóa của máy. Nên dùng tài khoản phụ.
- Video tối đa 1080p. Hình và tiếng là hai luồng riêng, ghép lúc phát.
- Tải về chạy bằng WorkManager: nhạc vào `Music/YTB`, video vào `Movies/YTB`. "Cao nhất" giữ nguyên tiếng Opus gốc, chỉ đóng gói lại thành `.ogg`. MP3 phải nén lại nên kém hơn. MP4 ghép hình H.264 với tiếng AAC, không nén lại.

## Giới hạn đã biết
- Thư mục chứa file `.nomedia` bị Android bỏ qua, nhạc trong đó không hiện.
- Tag tiếng Nhật/Trung ghi bằng bảng mã cũ (không phải UTF-8) có thể hiện lỗi chữ.
- Voice chat trong game có thể bị coi là cuộc gọi qua app và làm nhạc dừng. Khi đó tắt "Dừng cả khi gọi qua app".
- Chế độ "Giảm âm lượng": Android không cho biết luồng âm thanh nào của app nào, nên app đếm số luồng đang phát rồi trừ của mình. Có thể nhầm.
- Cuộc gọi dài hơn khoảng 10 phút thì nhạc có thể không tự phát tiếp, phải bấm phát lại.
- Bộ lọc nhạc chuông có thể bỏ nhầm hoặc sót.
