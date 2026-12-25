# Âm thanh

Cài đặt nằm ở **Cài đặt → Âm thanh**. Equalizer mở được cả từ màn hình Đang phát.

## Nghe lossless có thật sự lossless không
- App giải mã FLAC, WAV, và ALAC (tùy máy) không làm mất tiếng.
- Sau đó âm thanh đi qua bộ trộn của Android. Bộ trộn thường chạy ở 48 kHz, nên bài 44,1 hoặc 96 kHz có thể bị đổi mẫu trước khi ra loa. App nào phát theo cách thường cũng vậy.
- **Bluetooth luôn nén lại**, kể cả LDAC.
- Muốn giữ nguyên từng mẫu: DAC USB, Android 14 trở lên, bật **Bit-perfect**. Android 10 đến 13 có chế độ **gần bit-perfect**, xem dưới.
- File MP3, AAC đã mất tiếng từ lúc nén, không cách phát nào lấy lại được.

## Các mục
| Mục | Cần gì | Tác dụng |
|---|---|---|
| Bit-perfect qua DAC USB | Android 10+ và DAC USB. Bit-perfect thật cần Android 14+, máy và DAC có hỗ trợ | Gửi thẳng đúng tần số và số bit của bài. Tự tắt mọi hiệu ứng và ReplayGain vì các thứ này sửa âm thanh. Mặc định tắt. |
| Hi-Res (float output) | Bật được trên mọi máy, mặc định chỉ bật từ Android 14 | Giữ độ phân giải của bài 24-bit tới bộ trộn, thay vì cắt về 16-bit. |
| ReplayGain | File có tag ReplayGain hoặc R128 | Các bài to nhỏ khác nhau nghe đều hơn. Không tăng quá đỉnh để khỏi vỡ tiếng. File không có tag thì giữ nguyên. |
| Punch | Máy nào cũng dùng được | Trầm và nhịp mạnh hơn, giọng hát rõ hơn ở giữa, nhạc to hơn khoảng 1 dB. Tiếng trầm có Limiter riêng nên cú trống không kéo giọng hát xuống. Bật sẵn. |
| Smart EQ | Máy nào cũng dùng được | Đo mười dải của từng bài rồi bù nhẹ dải thiếu, giảm dải thừa, tối đa khoảng 4 dB. Nghe nhỏ thì bù thêm trầm. Bật sẵn. |
| Volume Leveler | Máy nào cũng dùng được | Đưa các bài về độ to gần nhau, tính theo ITU-R BS.1770. Bài đã có ReplayGain đang bật thì nhường ReplayGain. Bật sẵn. |
| AutoEQ tai nghe | Tai nghe có trong danh sách AutoEq, cần mạng lần đầu | Chỉnh theo số đo của đúng tai nghe đang nối. Tự nhận theo tên thiết bị, chọn tay được. Không chắc là tai nghe nào thì không chỉnh. Bật sẵn. |
| Equalizer | Máy nào cũng dùng được | 10 dải, 9 kiểu có sẵn, thêm tiếng trầm. App tự tính, không dùng bộ lọc của máy. |
| Panoramic Sound | Hay nhất khi dùng tai nghe | Bật sẵn ở chế độ Auto: tai nghe dùng Panorama, loa hoặc máy yếu dùng Wide. Thiết bị Bluetooth thì đoán theo tên. Tự chọn được Wide, Panorama hoặc 8D Audio, chỉnh được độ rộng, giữ nút để so với tiếng gốc ở cùng âm lượng. Máy có sẵn hiệu ứng riêng như Dolby Atmos thì chỉ nên bật một bên. Dùng số đo tai MIT KEMAR. |
| Spatial của máy | Android 13+, máy có Spatial Audio, đang nối tai nghe máy hỗ trợ | Android chỉ dựng âm vòm cho nhạc nhiều kênh, nên app tách nhạc thành 5.1 rồi để máy làm phần còn lại. Dùng thay Panoramic Sound. Nút chỉ hiện khi máy báo dùng được. Chưa thử trên máy thật. |
| Tốc độ, Pitch | | Từ 0,5 tới 2 lần, từ -12 tới +12 nửa cung. |

Bit-perfect không chạy được với bài có tần số mà DAC không nhận. Khi đó app tự phát theo cách thường.

## Android 10 đến 13: gần bit-perfect
Lệnh cho app gửi thẳng tới DAC mà không qua bộ trộn chỉ có từ Android 14. Ở máy cũ hơn, cùng công tắc đó làm được:
- chọn DAC USB làm nơi phát,
- gửi đúng tần số của file, dạng float để bài 24-bit không bị cắt,
- tắt Equalizer và ReplayGain.

Âm thanh vẫn đi qua bộ trộn của Android, nên hệ thống có thể đổi mẫu mà app không biết. Bảng thông tin ghi:
- **Khớp với file**: app gửi đúng tần số của file và DAC có nhận tần số đó. Không chứng minh được hệ thống không đổi mẫu ở giữa.
- **Có thể bị hệ thống resample**: DAC không báo có nhận tần số của file.
- **Bị resample xuống**: app đang gửi tần số thấp hơn file.

## Chip định dạng ở màn hình Đang phát
Ví dụ "FLAC · 24-bit · 96 kHz", "MP3 · 320 kbps · 44,1 kHz". Bấm vào để xem thiết bị đang phát và tần số xuất.
- Chữ **Bit-perfect** chỉ hiện khi đường xuất đã mở đúng định dạng của bài lossless.
- "Có thể bị resample" là suy ra từ tần số bộ trộn chính mà Android báo, không đo trực tiếp.
- Bluetooth chỉ ghi "Bluetooth": Android không cho app thường biết đang dùng codec nào.

## Kỹ thuật (code: `playback/audio/`)
- ReplayGain nằm trong `GainAudioSink`, vì Media3 bỏ qua AudioProcessor tự thêm khi xuất float.
- Media3 chỉ xuất 16-bit hoặc float, nên `AppAudioOutputProvider` đổi sang 24-bit hoặc 32-bit cho DAC. Giá trị 24-bit đi qua float rồi quay lại vẫn giữ nguyên.
- Đổi bit-perfect hoặc float phải tạo lại trình phát, nhạc khựng một chút.
- Chuyển bài liền mạch (gapless): cả hàng chờ nằm trong một trình phát, Media3 tự lo.

- Thứ tự xử lý: Smart EQ, Volume Leveler và AutoEQ (`SmartEngine`) → ReplayGain → Equalizer → Panoramic Sound → Punch → Limiter. Bản PC dùng cùng thuật toán.
- Panorama và Wide tách bài theo từng tần số (`Split`): phần giống nhau ở hai kênh là giọng hát và những gì ở giữa, phần không liên quan nhau là tiếng vang, còn lại là nhạc cụ hai bên. Mỗi phần có bộ lọc riêng, cộng lại vẫn đúng bằng bài gốc. Tách không tuyệt đối: nhạc cụ nằm ở giữa cũng đi cùng giọng hát.
- Panoramic Sound và Punch làm tiếng ra trễ khoảng 0,06 giây, xem video cũng trễ chừng đó.
- Limiter nhìn trước 3 mili giây, đo cả đỉnh nằm giữa hai mẫu và giữ dưới -1 dB, chừa chỗ cho codec Bluetooth.
- Tắt hết hiệu ứng thì âm thanh đi thẳng, không qua Limiter. Đang phát mà tắt thì có hiệu lực hoàn toàn từ lần tua hoặc phát lại.
- Punch chia trầm ở 130 Hz. Limiter của phần trầm nhìn trước 12 mili giây để không gây rè khi bass ngân dài.
- Punch đánh đổi một phần dải động lấy độ to. Muốn tiếng ít bị ép nhất thì tắt Punch.
- Media3 đệm sẵn nửa giây âm thanh đã xử lý. Khi đang mở mục Âm thanh hoặc Equalizer, app hạ xuống khoảng 0,12 giây để bấm là nghe khác ngay. Bluetooth vẫn có độ trễ riêng.

## Lưu ý
Bit-perfect chưa được kiểm tra với DAC USB thật.
