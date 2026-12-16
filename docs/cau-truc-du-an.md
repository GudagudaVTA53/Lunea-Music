# Cấu trúc dự án

## Sơ đồ thư mục

```
Lunea/
├── README.md               ← file này
├── .gitignore              ← chặn nhạc, khóa ký app, file build khỏi Git
├── docs/                   ← tài liệu
│   ├── build.md                         build và cài từ mã nguồn
│   ├── huong-dan-pin-theo-hang-may.md   tắt tối ưu pin cho Xiaomi, Oppo, Vivo, Samsung
│   ├── tu-sap-xep.md                    tab Lọc, cách app chia nhóm
│   ├── ai-phan-loai.md                  khóa AI, phân loại, tên Việt, Hỏi AI, Bộ sưu tập
│   ├── am-thanh.md                      lossless, bit-perfect, ReplayGain, bộ chỉnh âm
│   ├── nguon-thong-tin.md               nguồn lời, thông tin, ảnh bìa
│   ├── nguon-anh.md                     nguồn ảnh và font
│   ├── ghi-chu-ky-thuat.md              cách làm và giới hạn
│   └── giay-phep/                       giấy phép của mã nguồn và font dùng lại
└── android/                ← app Android (mở thư mục NÀY bằng Android Studio)
    └── app/src/main/java/com/nghenhac/app/
        ├── LuneaApp.kt, AppContainer.kt      khởi động app, tạo đối tượng dùng chung
        ├── data/            dữ liệu, không có giao diện
        │   ├── db/              database Room
        │   ├── library/         bài nhạc, quét MediaStore, kho thư viện
        │   ├── video/           đọc danh sách video trong máy
        │   ├── artwork/         đọc ảnh bìa, ảnh video, bộ nhớ đệm
        │   ├── youtube/         tab YTB: gọi YouTube Music, tài khoản, tải về (nguồn: docs/giay-phep/metrolist.md)
        │   ├── settings/        cài đặt phát nhạc, giao diện
        │   ├── update/          xem GitHub có bản mới chưa
        │   ├── ai/              gọi Gemini, cất khóa, phân loại và hỏi đáp
        │   └── sorting/         Tự sắp xếp: đo nhịp, độ mạnh, chia nhóm, bộ anime / VN, Vocaloid
        ├── playback/        phát nhạc nền: service, theo dõi cuộc gọi, app khác phát tiếng
        │   └── audio/           đường xuất âm thanh: bit-perfect, ReplayGain, bộ chỉnh âm
        ├── widget/          widget trình phát ngoài màn hình chính
        └── ui/              giao diện Compose, mỗi màn hình một thư mục
            ├── AppRoot.kt       khung chính: thanh điều hướng dưới, thanh phát nhỏ
            ├── library/         Thư viện: bài hát, album, nghệ sĩ, bộ sưu tập
            ├── video/           Video: danh sách và trình xem video
            ├── search/          ô tìm kiếm (nằm trong Thư viện)
            ├── youtube/         tab YTB: trang chủ, tìm kiếm, đăng nhập, nút tải
            ├── filter/          Lọc: chọn nhóm, Tự sắp xếp
            ├── ai/              Hỏi AI về từng bài
            ├── settings/        Cài đặt
            ├── audio/           mục Âm thanh, bộ chỉnh âm, chip định dạng
            ├── player/          thanh phát nhỏ, trình phát toàn màn hình
            ├── permission/      xin quyền đọc nhạc
            ├── theme/           màu sắc sáng / tối, bảng màu tự chọn
            └── common/          ảnh bìa, định dạng thời gian
```

Quy tắc chia tầng: `ui` chỉ gọi `data` và `playback` qua ViewModel; `data` không biết gì về giao diện;
`playback` chạy được cả khi không mở app.
