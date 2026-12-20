# AI phân loại, tên Việt, Hỏi AI

Dùng được Gemini, ChatGPT, Grok. App chỉ lên mạng khi bấm nút AI hoặc khi mở màn hình AI trong Cài đặt, còn lại vẫn chạy offline.

## Lấy khóa và dán vào app
| Nhà | Nơi tạo khóa | Ghi chú |
|---|---|---|
| Gemini | aistudio.google.com/apikey | Có gói miễn phí. Là nhà duy nhất dùng được cho Chép lời |
| ChatGPT | platform.openai.com/api-keys | Phải nạp tiền API, gói ChatGPT Plus không tính |
| Grok | console.x.ai/team/default/api-keys | Phải nạp tiền API |

Sao chép khóa rồi vào **Cài đặt** → **Nâng cao** → **AI** → bấm tên nhà → **Dán**. Hiện "Đã lưu ••••" kèm 4 ký tự cuối là xong.

Kéo tay nắm để xếp thứ tự: nhà trên hết lượt, hết tiền, khóa hỏng hay lỗi mạng thì app tự hỏi nhà dưới.
App chọn sẵn model rẻ, bấm vào tên model để đổi.

App tự kiểm tra khóa khi vừa dán và khi mở màn hình AI (nhiều nhất 5 phút một lần). Xanh là dùng được, vàng là đang hết lượt, đỏ là khóa hỏng hoặc bị chặn, xám là chưa biết. Bấm **Kiểm tra lại** thì app xem thêm còn lượt hay không, tốn một lượt rất nhỏ.

Muốn gỡ: bấm **Xóa** ở cùng chỗ đó. Nếu nghi khóa bị lộ thì xóa luôn khóa trên trang của nhà đó.
Khóa được mã hóa bằng Android Keystore, chỉ nằm trong máy. Đừng gửi khóa vào chat, Git hay ảnh chụp màn hình.

## Khóa dự phòng
Mỗi nhà thường chỉ cần một khóa. Muốn thêm thì bấm **Thêm khóa dự phòng**, tối đa 5 khóa mỗi nhà. Thứ tự thử khi gặp lỗi:
1. Khóa hết lượt, hết tiền hoặc hỏng: chuyển ngay sang khóa kế tiếp. Máy chủ bận: thử lại một lần rồi mới chuyển.
2. Hết khóa: thử lại với model rẻ bằng hoặc rẻ hơn của cùng nhà, nếu có.
3. Vẫn không được: sang nhà AI kế tiếp. Không còn nhà nào thì đợi hết thời gian nghỉ (tối đa 2 phút) rồi thử lại.

Riêng Vietsub thì không đợi: model bận thì hỏi ngay model rẻ khác, quá 4 giây chưa trả lời thì hỏi thêm một model nữa và lấy bản xong trước. Quá 40 giây thì dừng và báo lý do.

Dùng nhiều khóa để vượt giới hạn có thể trái điều khoản của nhà cung cấp.
Gemini tính giới hạn theo project, nên nhiều khóa trong cùng một project vẫn chung một hạn mức ([tài liệu của Google](https://ai.google.dev/gemini-api/docs/rate-limits)).

## Gửi gì cho AI
- Phân loại: tên bài, nghệ sĩ, album, tên file, tên thư mục, nhịp và độ mạnh app đo được.
- Hỏi AI: như trên, thêm nhóm đang gắn cho bài và câu hỏi.
- Thông tin và lời bài hát: xem [nguon-thong-tin.md](nguon-thong-tin.md).
- Tiếng của bài chỉ được gửi khi bấm Chép lời bằng AI và xác nhận.

Với gói miễn phí, Google có thể dùng nội dung gửi lên để cải thiện sản phẩm của họ. Gói miễn phí có giới hạn lượt,
app tự giữ dưới 10 lượt mỗi phút và tự đợi khi Google báo quá tải.

## Phân loại bằng AI (tab Lọc)
Mỗi lượt gửi 40 bài, hai lượt cùng lúc. AI điền: ngôn ngữ, tâm trạng, hoàn cảnh, thể loại, bộ anime / visual novel / game.
AI nhận ra bài hát thật nên hay đúng hơn cách đoán theo từ khóa, nhất là bài tên nước ngoài. Bài ít người biết thì AI vẫn có thể sai hoặc bỏ trống.

Thứ tự ưu tiên: bạn tự chọn > AI > app đoán.

## Đổi tên bài
- Tên nước ngoài: 打上花火 → "Uchiage Hanabi - Pháo hoa rực trời". Tên sai (tên kênh, "Official MV"...) cũng được gợi ý sửa.
- Phải duyệt mới đổi: bảng "Duyệt tên mới" hiện sau khi phân loại, mở lại bằng nút trong thẻ AI.
- Chỉ đổi tên hiện trong app, file nhạc giữ nguyên. Tìm bằng tên gốc, phiên âm hay tựa Việt đều ra.
- Tắt phiên âm: Cài đặt → Giao diện. Bỏ tên mới của một bài: tab Lọc, giữ lâu bài đó → "Trả lại tên trong file".

## Hỏi AI
Giữ lâu một bài → **Hỏi AI**, hoặc nút Hỏi AI trong trình phát. AI không nghe được file, chỉ trả lời theo tên bài và những gì nó biết,
nên câu trả lời về tone có thể sai. Cuộc trò chuyện không được lưu lại.

## Bộ sưu tập (Thư viện)
- **Nhạc Anime** và **Nhạc Visual Novel**: bên trong chia theo bộ, xếp OP, ED, Insert, OST rồi các bài khác.
- Bộ có cả anime lẫn visual novel thì vẫn chia hai bên, thêm một trang gộp ở **Bộ có cả anime và VN**.
- Chưa dùng AI thì app đoán theo thư mục. Để nhạc kiểu `Anime/Clannad/` là app tự hiểu bộ Clannad.
- Sai bộ: giữ lâu bài → **Bộ nhạc** để sửa. Anime và VN cần cùng "Tên chung" để có trang gộp.
- **Nhạc Vocaloid**: chia theo giọng hát ảo (Hatsune Miku, Kasane Teto...) hoặc theo producer, đổi ở đầu trang. Bài có nhiều giọng nằm ở mọi giọng. Bài vừa là Vocaloid vừa thuộc anime / VN thì có ở cả hai nơi.
- App tự nhận bài có tên giọng ở chỗ nghệ sĩ hoặc sau "feat." (như "feat. 初音ミク"). Bài không ghi tên giọng thì cần AI. Bài AI chưa xét Vocaloid thì bấm "Phân loại lại".

## Trong code
`data/ai/`: `AiHub.kt` (thứ tự các nhà, khóa), `KeySlot.kt` (từng khóa, giới hạn lượt), `AiEngine.kt` và `AiEngines.kt` (gọi API từng nhà), `AiVendor.kt` (tên model), `AiPrompts.kt` (lời dặn AI), `AiRepository.kt`, `ApiKeyStore.kt`.
Đoán bộ theo thư mục: `data/sorting/SongSource.kt`. Nhận giọng Vocaloid: `data/sorting/Vocaloid.kt`. Chia bộ: `ui/library/SourceGroups.kt`.
