# Lời bài hát, thông tin bài, ảnh bìa

Trong trình phát lớn: vuốt đĩa **sang phải** ra Lời, vuốt thêm lần nữa ra Đang chờ và Đã nghe, **sang trái** ra Thông tin. Bấm quay lại để về đĩa.

## Khi nào app lên mạng
- Mở trang Lời mà bài chưa có lời.
- Bấm Tìm lại, Dịch, Phiên âm, Chép lời bằng AI, Tìm thêm thông tin, hoặc mở bảng chọn ảnh bìa.
- Mở trang Thông tin, nếu đã bật "Tự tìm khi mở trang Thông tin" (mặc định tắt).
- Bấm "Tìm ảnh bìa cho bài thiếu ảnh" (chỉ dùng Wi-Fi, bấm Dừng là ngừng).

App chỉ gửi tên bài, nghệ sĩ, album, thời lượng. Riêng "Chép lời bằng AI" gửi tiếng của bài cho Gemini, và luôn hỏi trước.
Dịch và Phiên âm gửi lời bài hát cho AI đang dùng.

## Lời
Thứ tự: bản đã lưu, lời trong file, file .lrc hoặc .txt cạnh bài, LRCLIB, rồi NetEase và Kugou nếu bật.
Android 11 trở lên thường không cho app đọc file .lrc cạnh bài. Khi đó dùng "Mở file .lrc".
Lời có giờ thì chạy theo nhạc, bấm vào dòng để tua tới đó.

## Thông tin
1. AI đoán tên gốc, ca sĩ, ngôn ngữ, loại bài. Nhờ vậy bài ghi tên Việt ("Vô Cơ") vẫn tra được bằng tên gốc (无羁).
2. Hỏi các trang hợp với bài đó cùng lúc. Trang lỗi hoặc chậm thì bỏ qua.
3. Mục nào còn thiếu thì nhờ AI tra web, có kèm link.

| Loại bài | Trang được hỏi trước |
|---|---|
| Anime | AnimeThemes, VocaDB, AniList, Bangumi |
| Vocaloid, game, visual novel | VocaDB, AnimeThemes, VNDB, Bangumi |
| Nhạc Trung, tiên hiệp, kiếm hiệp, cổ trang | NetEase, QQ Music (nếu bật), Bangumi, Wikidata |
| Mọi bài | MusicBrainz, iTunes, Deezer, và Spotify, Last.fm, Discogs, Genius nếu có khóa |

Mỗi dòng có ghi nguồn. Các nguồn nói khác nhau thì hiện cả hai, bấm vào dòng để chọn hoặc tự sửa. File nhạc không bị sửa.

## Ảnh bìa
Ưu tiên: ảnh bạn chọn, ảnh trong file, cover.jpg / folder.jpg cạnh bài, ảnh tải về, cuối cùng là hình đĩa app tự vẽ.
App chỉ tự gán ảnh khi khớp đúng album. Không chắc thì để bạn chọn: trang Thông tin → bấm vào ảnh.

## Khóa riêng (không bắt buộc)
Cài đặt → Nâng cao → Nguồn thông tin. Khóa được mã hóa, chỉ nằm trong máy.

- **Spotify**: chỉ lấy thông tin và ảnh bìa. Spotify không cho app ngoài lấy lời. Vào developer.spotify.com/dashboard → Create app, điền tên tùy ý,
  Redirect URI `http://127.0.0.1:8888/callback`, chọn Web API. Vào Settings của app vừa tạo, chép Client ID và Client Secret.
  Tài khoản tạo app cần có Premium.
- **Last.fm**: last.fm/api/account/create, chép API key.
- **Discogs**: discogs.com/settings/developers → Generate new token.
- **Genius**: genius.com/api-clients, chép Client Access Token. Chỉ lấy thông tin, không lấy lời.

## Nguồn không chính thức
NetEase, QQ Music, Kugou không có API công khai, mặc định tắt và có thể hỏng bất cứ lúc nào. QQ Music chỉ dùng cho thông tin, không có lời.

## Trong code
`data/info/`: `InfoRepository.kt` (chọn trang, ghép kết quả), `CatalogFinders.kt`, `SpecialFinders.kt`, `LyricsFinders.kt` (hỏi từng trang),
`SongMatch.kt` (so khớp bài), `LyricsRepository.kt`, `FileReader.kt`. Ảnh: `data/artwork/ArtworkStore.kt`, `CoverWorker.kt`.
