# Script cài/cập nhật bản cá nhân qua ADB

`scripts/install-personal.ps1` cài/cập nhật APK debug bằng `adb install -r`, cấp quyền Notification Listener bằng `adb shell cmd notification allow_listener` và xác nhận lại trong `enabled_notification_listeners`. Script không build, không root, không `settings put`, không tự uninstall, không đọc/in nội dung thông báo.

## Yêu cầu

- JDK: JBR của Android Studio `D:\AndroidStudio\Studio\jbr` (OpenJDK 25).
- Android SDK: `D:\AndroidStudio\SDK` (platform `android-37.0`, build-tools `36.0.0`).
- `adb`: `C:\Program Files\platform-tools\adb.exe` (hoặc trong `%ANDROID_HOME%\platform-tools`, hoặc truyền `-Adb`).
- Thiết bị Redmi 13C bật USB debugging và đã chấp nhận hộp thoại RSA.

## Build

```powershell
$env:JAVA_HOME = 'D:\AndroidStudio\Studio\jbr'
$env:ANDROID_HOME = 'D:\AndroidStudio\SDK'
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

APK debug: `app\build\outputs\apk\debug\app-debug.apk`.

## Chạy script

```powershell
powershell -ExecutionPolicy Bypass -File scripts\install-personal.ps1
```

Tham số:

- `-Apk <path>`: mặc định `app\build\outputs\apk\debug\app-debug.apk`.
- `-Serial <serial>`: bắt buộc khi có nhiều thiết bị.
- `-Adb <path>`: mặc định dò `%ANDROID_HOME%\platform-tools\adb.exe`, `C:\Program Files\platform-tools\adb.exe`, rồi `PATH`.

Kết quả thành công in `[PASS] Install`, `[PASS] Listener granted` và exit 0.

Exit code khi lỗi:

| Code | Nhóm lỗi |
|---|---|
| 1 | Không tìm thấy / không chạy được adb |
| 2 | Thiết bị: rỗng, unauthorized, offline, nhiều thiết bị, không khớp `-Serial` |
| 3 | Không tìm thấy APK |
| 4 | `adb install -r` thất bại |
| 5 | `allow_listener` thất bại hoặc chưa có trong `enabled_notification_listeners` (BLOCKED cổng D1.1 — báo Founder) |
| 6 | Không xác nhận được package `vn.sothuchi` sau khi cài |

## Thiết lập HyperOS lần đầu

1. Bật Tùy chọn nhà phát triển > Gỡ lỗi USB (USB debugging).
2. Bật thêm **Cài đặt qua USB** (Install via USB) và **Gỡ lỗi USB (bảo mật)** (USB debugging (Security settings)) nếu máy có.
3. Cắm cáp dữ liệu, mở khóa máy và chấp nhận hộp thoại RSA.
4. Nếu Play Protect cảnh báo khi cài APK debug, xem/chấp nhận theo UI hệ thống.
5. Chạy lại script. Không root, không bypass bảo mật; nếu `allow_listener` vẫn thất bại, giữ nguyên output và báo Founder (bật tay trong Cài đặt không thay thế AC1).

## Lệnh evidence trên thiết bị

```powershell
$adb = 'C:\Program Files\platform-tools\adb.exe'
& $adb devices
& $adb shell pm list packages | Select-String -Pattern 'com\.VCB|com\.vnpay\.bidv|vn\.com\.vng\.zalopay'
& $adb shell settings get secure enabled_notification_listeners
```

Kiểm tra logcat không chứa nội dung thông báo (làm sau khi `logcat -c`, thao tác phát sinh thông báo, rồi đọc):

```powershell
& $adb logcat -c
# ... thao tác trên máy ...
& $adb logcat -d | Select-String -Pattern 'vn\.sothuchi'
```

Kiểm tra DB app-private (chỉ bản debug mới dùng được `run-as`):

```powershell
& $adb shell run-as vn.sothuchi ls -l databases
& $adb exec-out run-as vn.sothuchi cat databases/sothuchi.db > D:\Projects\so-thu-chi-evidence\sothuchi.db
```

DB `drafts` chỉ có 7 cột: `id, source, amountVnd, direction, occurredAtEpochMs, balanceVnd, dedupeKey` — không có raw text. Không dùng `dumpsys notification` khi lấy evidence.

Audit APK (merged manifest):

```powershell
$aapt2 = 'D:\AndroidStudio\SDK\build-tools\36.0.0\aapt2.exe'
$apk = 'app\build\outputs\apk\debug\app-debug.apk'
& $aapt2 dump permissions $apk
& $aapt2 dump badging $apk
& $aapt2 dump xmltree --file AndroidManifest.xml $apk
& 'D:\AndroidStudio\SDK\build-tools\36.0.0\apksigner.bat' verify --print-certs $apk
```

## Vòng rebuild — cài lại

1. Sửa code/parser (kèm fixture synthetic + JVM test cho mỗi thay đổi).
2. `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
3. `powershell -ExecutionPolicy Bypass -File scripts\install-personal.ps1`

`adb install -r` giữ DB draft và quyền listener đã cấp; script xác nhận lại quyền. Nếu gặp `INSTALL_FAILED_VERSION_DOWNGRADE`, tăng `versionCode` trong `app/build.gradle.kts` rồi build lại.

**Không uninstall app** giữa các lần test: `allowBackup=false` nên gỡ app sẽ mất toàn bộ draft.

## Lưu ý dữ liệu

- Không đưa raw text thông báo thật, OTP/PIN/mã xác thực, số tài khoản, số tiền thật vào repo, chat, issue hay evidence.
- Khi cần sửa parser theo thông báo thật, mô tả format ẩn danh (vị trí field, từ khóa, kiểu phân cách; thay số tiền/tài khoản/đối tác bằng placeholder).
- Thời gian draft là `sbn.postTime` (thời điểm máy nhận thông báo), hiển thị theo múi giờ thiết bị.
