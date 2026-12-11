# YuhCarBox

App Android (Java thuần, không AndroidX, giao diện dựng bằng code) cho box Carlinkit Ambient
(chip 6225, Android 13, màn 1920x720), nối xe Mitsubishi qua Android Auto có dây.
Đây là app Android, không theo chuẩn PWA của `YuhAppKit`.

- `app/` – **Wheel Keys** (`com.yuhtahn.wheelkeys`): dịch vụ Trợ năng đổi chức năng nút vô lăng
  (bấm 1 lần / 2 lần / giữ), nút back nổi, thanh bên trái kiểu iPhone Duo phủ lên thanh gốc,
  dải che thanh tiêu đề cửa sổ ô app của Car Home.
- `launcher/` – **Car Home** (`com.yuhtahn.carhome`): màn hình chính. Ô trái chạy app thật trong
  cửa sổ nổi (mặc định YouTube Music, không có thì YouTube), giờ, âm lịch, đếm ngược, app ghim,
  đồng hồ tốc độ GPS.

Build: `./gradlew :app:assembleRelease :launcher:assembleRelease` (JDK 17, SDK trong `local.properties`).
Cài lên box và các lệnh `adb` cần chạy một lần: xem `README.md`.

Lưu ý khi sửa:
- Cài lại Wheel Keys làm dịch vụ Trợ năng bị gỡ ràng buộc: tắt rồi bật lại trong
  `settings secure enabled_accessibility_services` (lệnh trong README).
- Nút giọng nói (SEARCH) bị Carlinkit giữ, nút gọi/cúp không gửi gì khi dùng Android Auto.
- `cmd window set-ignore-orientation-request true` mất sau mỗi lần khởi động lại box.
