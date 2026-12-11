# Wheel Keys

App Android nhỏ cho box Carlinkit Ambient (Android 13, kết nối xe qua Android Auto):

- Đổi chức năng nút vô lăng theo 3 kiểu bấm: bấm 1 lần, bấm 2 lần, giữ lâu.
- Nút back nổi: chạm để quay lại, giữ để về màn hình chính, kéo để đổi chỗ.

App chạy bằng dịch vụ Trợ năng (AccessibilityService) để lọc phím.

## Phím vô lăng box nhận được (Android Auto, xe Mitsubishi)

| Nút | Mã phím | Giữ lâu |
|---|---|---|
| Giọng nói | `KEYCODE_SEARCH` (84), nhưng box Carlinkit giữ phím này để mở trợ lý nên app không nhận được | |
| Bài tiếp | `KEYCODE_MEDIA_NEXT` (87) | không, xe gửi nhấn và nhả cùng lúc |
| Bài trước | `KEYCODE_MEDIA_PREVIOUS` (88) | không |
| Nghe / cúp máy | không gửi vào box khi dùng Android Auto | |

## Build và cài

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Bật dịch vụ Trợ năng qua adb (giữ dịch vụ của Carlinkit):

```bash
adb shell settings put secure enabled_accessibility_services \
  com.carsyso.main/com.carsyso.main.misc.accessibility.AccessibilityHookerService:com.yuhtahn.wheelkeys/com.yuhtahn.wheelkeys.WheelKeysService
adb shell settings put secure accessibility_enabled 1
```

Cần `local.properties` trỏ tới Android SDK (`sdk.dir=...`).

# Car Home (launcher)

Module `launcher`: màn hình chính cho box. Ô bên trái chạy app thật trong cửa sổ nổi (mặc định
YouTube Music, không có thì YouTube; giữ ô để đổi app), đồng hồ, 7 app ghim + Tất cả ứng dụng,
đồng hồ tốc độ theo GPS.

Cần bật trên box (một lần):

```bash
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb shell settings put global hidden_api_policy 1
adb shell settings put secure icon_blacklist location,wifi,mobile,bluetooth,battery,clock,airplane,volume,zen,alarm_clock,headset,hotspot,rotate,cast,data_saver,ethernet,vpn,nfc,managed_profile,mute,speakerphone,call_strength,sensors_off
adb shell appops set com.yuhtahn.wheelkeys MANAGE_EXTERNAL_STORAGE allow
# Mất sau mỗi lần khởi động lại box: cho app trong ô theo đúng khung, không tự xoay ngang
adb shell cmd window set-ignore-orientation-request true
adb shell pm grant com.yuhtahn.carhome android.permission.ACCESS_FINE_LOCATION
adb shell cmd package set-home-activity com.yuhtahn.carhome/.HomeActivity
```

Quay về launcher Carlinkit:

```bash
adb shell cmd package set-home-activity com.android.launcher3/.uioverrides.QuickstepLauncher
```
