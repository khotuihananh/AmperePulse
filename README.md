# AmperePulse

Ứng dụng Android theo dõi dòng điện sạc/xả pin, ước tính sức khỏe pin, theo dõi tốc độ mạng thời gian thực và thống kê lưu lượng mạng theo ngày/tháng, viết bằng Kotlin & Jetpack Compose.

## Tính năng chính

- **Giám sát Sạc & Xả thời gian thực**:
  - Đo dòng điện tức thời (`mA` / `A`), công suất (`W`), điện áp (`mV`), nhiệt độ (`°C`) và biểu đồ thời gian thực.
  - Tự động hiệu chuẩn đơn vị (`µA` / `mA`), đảo dấu cực tính (`PolarityMode`), hỗ trợ pin kép (`x2`), và ước tính thời gian sạc/xả còn lại.
  - Cảnh báo đạt ngưỡng phần trăm pin mục tiêu (`chargeAlarmPercent`) bằng âm thanh / rung.
- **Sức khỏe pin & Lịch sử phiên**:
  - Tự động phát hiện dung lượng thiết kế qua `PowerProfile` / sysfs (cho phép chỉnh tay).
  - Ước tính dung lượng thực tế, độ chai pin, số chu kỳ sạc, lưu lịch sử phiên sạc/xả và xuất dữ liệu CSV.
- **Tốc độ mạng & Thống kê lưu lượng**:
  - Đo tốc độ tải xuống/tải lên (`B/s • KB/s • MB/s` hoặc `bps • Kbps • Mbps`), vẽ biểu đồ trực tiếp và thống kê lưu lượng Di động / WiFi theo ngày và tháng (hỗ trợ đồng bộ `NetworkStatsManager` khi cấp quyền Usage Access).
- **Thông báo trên thanh trạng thái (`BatteryMonitorService`)**:
  - Tự động chuyển đổi biểu tượng thanh trạng thái: hiển thị dòng sạc (`A`) khi cắm sạc và tốc độ mạng khi rút sạc; vuốt xuống để xem cả tốc độ mạng, lưu lượng trong ngày và dòng sạc.
  - Tự động lên lịch lại qua `ChargingTriggerJobService` và `BootCompletedReceiver`.

## Yêu cầu hệ thống & Công nghệ

- **Min SDK**: Android 8.0 (API 26)
- **Target / Compile SDK**: Android 15 (API 35)
- **Ngôn ngữ & UI**: Kotlin `2.0.21`, Jetpack Compose (Material 3), Android Gradle Plugin `8.7.3`
- **JDK**: Java 17+

## Cấu trúc dự án

```text
AmperePulse/
├── app/
│   ├── src/main/
│   │   ├── AndroidManifest.xml
│   │   ├── java/com/amperepulse/battery/
│   │   │   ├── AmperePulseApp.kt
│   │   │   ├── MainActivity.kt
│   │   │   ├── data/          # BatteryMonitorEngine, Readers, Codecs, Storage
│   │   │   ├── domain/        # BatteryMath, NetworkMath, Models
│   │   │   ├── service/       # BatteryMonitorService, NotificationHelper, IconRenderer, BootReceiver
│   │   │   └── ui/            # Screens, Components, Theme
│   │   └── res/
│   └── src/test/java/com/amperepulse/battery/
│       ├── BatteryMathTest.kt
│       ├── BatterySessionCodecTest.kt
│       └── NetworkMathTest.kt
├── gradle/wrapper/
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## Hướng dẫn Build & Test

1. Mở dự án trong Android Studio hoặc thiết lập `ANDROID_HOME` (hoặc `local.properties` với `sdk.dir=...`).
2. Chạy unit test:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. Build bản Debug hoặc Release APK:
   ```bash
   ./gradlew assembleDebug
   ./gradlew assembleRelease
   ```
   *(Lưu ý: `release` trong `app/build.gradle.kts` hiện bật `isMinifyEnabled = true`, `isShrinkResources = true` và đang trỏ tới `signingConfigs.getByName("debug")` để kiểm thử nhanh — hãy thay bằng keystore phát hành của bạn trước khi đưa lên store.)*
