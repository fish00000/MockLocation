# MockLocation - Android GPS Mock Location Tool

> An Android app that injects mock GPS coordinates into the system, affecting all other apps including WeChat Work (企业微信).

## Features

- **Amap/Gaode Tile Map**: Native `ImageView` + Canvas rendering with tiles from `wprd0*.is.autonavi.com`. No WebView, no Chromium, smooth performance even on low-end devices.
- **Zoom**: Pinch-to-zoom (10x-19x) and `+`/`-` buttons. Zoom 1-18 uses `style=8`, zoom 19 uses `style=7`.
- **Drag & Tap**: Drag to pan with live visual feedback (`DragImageView` with canvas translation). Tap to move the red center dot to a new location.
- **Reverse Geocoding**: Shows human-readable place names via the free Photon API (`photon.komoot.io`), accessible from China without API keys.
- **Mock Location Service**: Foreground service using `LocationManager.addTestProvider()` + `setTestProviderLocation()` to inject fake GPS every 3 seconds. Uses reflection-based provider injection for MIUI/HyperOS compatibility.
- **Wandering Mode**: Adds small random offsets to simulate natural movement.
- **Location Persistence**: Saves last selected coordinates to `SharedPreferences` for reuse across sessions.
- **Parallel Tile Loading**: 4-thread pool with `CountDownLatch` for fast map rendering.

## Tech Stack

- Java, Android SDK 24-34 (Android 7.0 - Android 14)
- AndroidX, Material Components, ConstraintLayout
- Gson (JSON serialization)
- No Google Play Services required

## Build

```bash
# Requires JDK 21 and Android SDK
export JAVA_HOME="/path/to/jdk-21"
export ANDROID_HOME="/path/to/android-sdk"

./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

## Setup on Device

1. Enable **Developer Options** on your Android device
2. Enable **Allow Mock Locations** (Settings → Developer Options → Select mock location app → choose this app)
3. Grant **Location Permission** when prompted
4. Install and run the app

## How It Works

1. **Map Tiles**: Downloads tiles from Amap (Gaode) tile servers via `HttpURLConnection` in background threads, stitches them into a composite bitmap.
2. **Coordinate Conversion**: Uses Mercator projection formulas and matrix inversion (`getImageMatrix().invert()`) to convert between screen pixels, bitmap coordinates, and lat/lng.
3. **Mock Provider Injection**: Registers test providers for `gps`, `network`, `fused`, and custom provider names. Falls back to reflection-based injection when MIUI blocks standard `addTestProvider()`.
4. **Foreground Service**: Runs as a persistent foreground service with a notification, ensuring the mock location is not killed by the system.

## Limitations

- Mock location detection: Some apps (e.g., DingTalk/钉钉) may detect mock locations through `isFromMockProvider()` or custom anti-fraud checks. This app works with WeChat Work (企业微信) but results may vary with other apps.
- Google Maps tiles are blocked in China; this app uses Amap (Gaode) tiles instead.

## License

MIT

---

# MockLocation - Android GPS 模拟定位工具

> 一款 Android 模拟定位应用，可向系统注入虚假 GPS 坐标，影响所有其他应用，包括企业微信。

## 功能特性

- **高德地图瓦片渲染**: 原生 `ImageView` + Canvas 渲染，瓦片来自 `wprd0*.is.autonavi.com`。无需 WebView，无 Chromium 依赖，低端设备也能流畅运行。
- **缩放**: 双指缩放（10x-19x）及 `+`/`-` 按钮。缩放级别 1-18 使用 `style=8`，19 使用 `style=7`。
- **拖拽与点击**: 拖拽平移带实时视觉反馈（`DragImageView` 画布偏移）。点击移动红色中心点到新位置。
- **反向地理编码**: 通过免费的 Photon API（`photon.komoot.io`）显示可读地址名称，国内可直接访问，无需 API Key。
- **模拟定位服务**: 前台服务，每 3 秒注入一次虚假 GPS 坐标。使用 `LocationManager.addTestProvider()` + `setTestProviderLocation()`，MIUI/HyperOS 兼容采用反射注入。
- **随机漂移模式**: 添加小幅随机偏移，模拟自然移动。
- **位置记忆**: 自动保存上次选择的坐标到 `SharedPreferences`，下次打开自动恢复。
- **并行瓦片加载**: 4 线程池 + `CountDownLatch`，地图渲染更快。

## 技术栈

- Java, Android SDK 24-34（Android 7.0 - Android 14）
- AndroidX, Material Components, ConstraintLayout
- Gson（JSON 序列化）
- 无需 Google Play 服务

## 编译

```bash
# 需要 JDK 21 和 Android SDK
export JAVA_HOME="/path/to/jdk-21"
export ANDROID_HOME="/path/to/android-sdk"

./gradlew assembleDebug
```

APK 输出路径: `app/build/outputs/apk/debug/app-debug.apk`

## 设备配置

1. 开启 Android 设备的 **开发者选项**
2. 开启 **允许模拟位置**（设置 → 开发者选项 → 选择模拟位置信息应用 → 选择本应用）
3. 首次运行时授予 **定位权限**
4. 安装并运行应用

## 工作原理

1. **地图瓦片**: 通过 `HttpURLConnection` 从高德瓦片服务器下载瓦片，在后台线程中拼合成完整位图。
2. **坐标转换**: 使用墨卡托投影公式和矩阵求逆（`getImageMatrix().invert()`）在屏幕像素、位图坐标和经纬度之间互相转换。
3. **Mock Provider 注入**: 为 `gps`、`network`、`fused` 及自定义 provider 注册测试 provider。MIUI 阻止标准 `addTestProvider()` 时自动回退到反射注入。
4. **前台服务**: 以持久前台服务方式运行，带通知栏显示，确保模拟定位不会被系统杀死。

## 已知限制

- **模拟定位检测**: 部分应用（如钉钉）可能通过 `isFromMockProvider()` 或自定义反作弊检测识别模拟定位。本应用已验证在企业微信中生效，其他应用效果可能不同。
- **Google 地图不可用**: 国内无法访问 Google Maps 瓦片，本应用使用高德地图瓦片替代。

## 许可证

MIT
