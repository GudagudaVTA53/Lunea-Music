# Âm thanh

Cài đặt nằm ở **Cài đặt → Âm thanh**. Bộ chỉnh âm mở được cả từ màn hình Đang phát.

## Nghe lossless có thật sự lossless không
- App giải mã FLAC, WAV, và ALAC (tùy máy) không làm mất tiếng.
- Sau đó âm thanh đi qua bộ trộn của Android. Bộ trộn thường chạy ở 48 kHz, nên bài 44,1 hoặc 96 kHz có thể bị đổi mẫu trước khi ra loa. App nào phát theo cách thường cũng vậy.
- **Bluetooth luôn nén lại**, kể cả LDAC.
- Muốn giữ nguyên từng mẫu: DAC USB, Android 14 trở lên, bật **Bit-perfect**. Android 10 đến 13 có chế độ **gần bit-perfect**, xem dưới.
- File MP3, AAC đã mất tiếng từ lúc nén, không cách phát nào lấy lại được.

## Các mục
| Mục | Cần gì | Tác dụng |
|---|---|---|
| Bit-perfect qua DAC USB | Android 10+ và DAC USB. Bit-perfect thật cần Android 14+, máy và DAC có hỗ trợ | Gửi thẳng đúng tần số và số bit của bài. Tự tắt bộ chỉnh âm và ReplayGain vì hai thứ này sửa âm thanh. Mặc định tắt. |
| Xuất float (Hi-Res) | Bật được trên mọi máy, mặc định chỉ bật từ Android 14 | Giữ độ phân giải của bài 24-bit tới bộ trộn, thay vì cắt về 16-bit. |
| Cân âm lượng (ReplayGain) | File có tag ReplayGain hoặc R128 | Các bài to nhỏ khác nhau nghe đều hơn. Không tăng quá đỉnh để khỏi vỡ tiếng. File không có tag thì giữ nguyên. |
| Bộ chỉnh âm | Máy có bộ lọc Equalizer của Android | Kiểu có sẵn của máy, chỉnh từng dải, thêm tiếng trầm. |

Bit-perfect không chạy được với bài có tần số mà DAC không nhận. Khi đó app tự phát theo cách thường.

## Android 10 đến 13: gần bit-perfect
Lệnh cho app gửi thẳng tới DAC mà không qua bộ trộn chỉ có từ Android 14. Ở máy cũ hơn, cùng công tắc đó làm được:
- chọn DAC USB làm nơi phát,
- gửi đúng tần số của file, dạng float để bài 24-bit không bị cắt,
- tắt bộ chỉnh âm và ReplayGain.

Âm thanh vẫn đi qua bộ trộn của Android, nên hệ thống có thể đổi mẫu mà app không biết. Bảng thông tin ghi:
- **Khớp với file**: app gửi đúng tần số của file và DAC có nhận tần số đó. Không chứng minh được hệ thống không đổi mẫu ở giữa.
- **Có thể bị hệ thống đổi mẫu**: DAC không báo có nhận tần số của file.
- **Bị hạ mẫu**: app đang gửi tần số thấp hơn file.

## Chip định dạng ở màn hình Đang phát
Ví dụ "FLAC · 24-bit · 96 kHz", "MP3 · 320 kbps · 44,1 kHz". Bấm vào để xem thiết bị đang phát và tần số xuất.
- Chữ **Bit-perfect** chỉ hiện khi đường xuất đã mở đúng định dạng của bài lossless.
- "Có thể bị hạ mẫu" là suy ra từ tần số bộ trộn chính mà Android báo, không đo trực tiếp.
- Bluetooth chỉ ghi "Bluetooth": Android không cho app thường biết đang dùng codec nào.

## Kỹ thuật (code: `playback/audio/`)
- ReplayGain nằm trong `GainAudioSink`, vì Media3 bỏ qua AudioProcessor tự thêm khi xuất float.
- Media3 chỉ xuất 16-bit hoặc float, nên `AppAudioOutputProvider` đổi sang 24-bit hoặc 32-bit cho DAC. Giá trị 24-bit đi qua float rồi quay lại vẫn giữ nguyên.
- Đổi bit-perfect hoặc float phải tạo lại trình phát, nhạc khựng một chút.
- Chuyển bài liền mạch (gapless): cả hàng chờ nằm trong một trình phát, Media3 tự lo.

## Lưu ý
Bit-perfect chưa được kiểm tra với DAC USB thật.
