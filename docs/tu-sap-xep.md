# Tự sắp xếp và tab Lọc

## Dùng thế nào
1. Mở tab **Lọc** ở thanh dưới.
2. Bấm **Bắt đầu** ở thẻ "Tự sắp xếp". App nghe thử khoảng 25 giây giữa mỗi bài (không phát ra loa) để đo nhịp và độ mạnh. Vài trăm bài mất vài phút, rời màn hình vẫn chạy tiếp.
3. Chọn nhóm để lọc: **Hoàn cảnh** (Đi đường cháy / Đi đường chill / Đi ngủ), **Tâm trạng** (Vui / Buồn), **Ngôn ngữ**. Bấm **Phát** để nghe cả danh sách.
4. Bài bị xếp sai: giữ lâu vào bài, chọn nhóm đúng. App nhớ lựa chọn này, lần sau không đoán lại. Bấm lại nhóm đã chọn để trả về cho app tự đoán.

## Nguyên tắc
- Sắp xếp **ảo**: chỉ lưu trong database của app. Không di chuyển, đổi tên hay sửa file nhạc.
- Tự sắp xếp chạy hoàn toàn trên máy, không cần mạng. Nghe thử 2 đến 4 bài cùng lúc tùy máy. Phân loại bằng AI là nút riêng, cần mạng: xem [ai-phan-loai.md](ai-phan-loai.md).
- Bài mới chép vào: bấm Bắt đầu lại, app chỉ nghe các bài chưa xếp.

## App đoán thế nào (code: `data/sorting/`)
| Nhóm | Cách đoán |
|---|---|
| Ngôn ngữ | Chữ trong tên bài, nghệ sĩ, album, tên file, thư mục: có kana → Nhật, Hangul → Hàn, chỉ chữ Hán → Trung, dấu tiếng Việt → Việt, chữ Latin → Âu Mỹ. Có chữ "instrumental", "off vocal", "karaoke"... → Không lời. Tên Vocaloid (Miku, Teto...) → Nhật. |
| Tâm trạng | Từ khóa trong tên (buồn, khóc, sad, 涙... / vui, happy, 楽し...). Không có từ khóa thì theo độ mạnh: mạnh và nhanh → Vui, nhẹ và chậm → Buồn. |
| Hoàn cảnh | Từ khóa (remix, edm, nightcore → Cháy; lofi, acoustic, slowed → Chill; sleep, ru, piano ru ngủ → Ngủ). Không có thì theo đo: độ mạnh ≥ 0,62 và nhịp ≥ 105 → Cháy; độ mạnh ≤ 0,35 → Ngủ; còn lại → Chill. |

Giới hạn: đây là đoán theo tên và âm lượng, không hiểu lời bài hát. Bài sai tên (tải từ nhiều nguồn) sẽ đoán sai ngôn ngữ cho tới khi dùng **Phân loại bằng AI** hoặc sửa tay.

## Ẩn hiện nhóm, thể loại
- Bấm tên nhóm (Hoàn cảnh, Tâm trạng...) để ẩn hoặc hiện các chip. App nhớ lựa chọn. Nhóm đang ẩn mà có chip được chọn thì ghi số lượng, ví dụ "Ngôn ngữ · 2".
- Thể loại do AI ghi. Các cách viết khác nhau được gộp lại (Lo-fi, LOFI → Lofi).
- AI ghi thể loại là Anime, Nhạc game, Visual Novel, Vocaloid thì bài được tính vào **Nguồn**, không hiện ở Thể loại. Sửa tay nguồn của bài thì lấy theo bạn.
Code: `data/sorting/Genre.kt`.

## Bài có nhiều nghệ sĩ (tab Nghệ sĩ)
App tách tên theo "feat.", "ft.", "&", "x", "và", dấu phẩy, dấu gạch chéo...
- Ai trong bài cũng có từ 3 bài trở lên trong máy: có thêm trang chung "A & B" (ghi "Kết hợp"), bài vẫn nằm ở trang từng người.
- Có người dưới 3 bài: bài chỉ nằm ở trang người có nhiều bài nhất. Bằng nhau thì lấy người ghi trước.
- Nhóm có dấu & trong tên (Simon & Garfunkel) giữ nguyên nếu có từ 3 bài và không ai trong nhóm có bài hát riêng.

Đổi mốc 3 bài: `MIN_SONGS_FOR_COMBO` trong `ui/library/ArtistGroups.kt`.

## Nguồn: Anime, Visual Novel, Game, Vocaloid
Hàng chip **Nguồn** trong tab Lọc, và mục **Bộ sưu tập** trong Thư viện chia tiếp theo bộ, theo giọng. Xem [ai-phan-loai.md](ai-phan-loai.md).

## Sắp xếp bằng AI

Mở Thư viện > Playlist > Xếp bằng AI, hoặc Cài đặt > AI. Nhắn muốn xếp thế nào, ví dụ "chia theo ngôn ngữ, riêng Sơn Tùng một nhóm".
AI trả về các nhóm để xem trước, nhắn thêm để sửa, bấm Lưu thì thành playlist. Trùng tên playlist đã có thì bài được thêm vào đó.
App gửi tên bài, nghệ sĩ, album, tên file, tên thư mục và nhãn đã phân loại cho nhà AI đang dùng. Không gửi file nhạc, không di chuyển file.
