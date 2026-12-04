# Goodtime 定制测试版

本项目是基于 [adrcotfas/goodtime](https://github.com/adrcotfas/goodtime) 的非官方独立定制版。目前面向 Android，沿用上游的 Kotlin Multiplatform、Compose Multiplatform 和 Gradle 构建。

- 上游基线为 [Goodtime 3.3.0](https://github.com/adrcotfas/goodtime/releases/tag/3.3.0)，提交 `9b0f450cdacfc9b40a21270f25c20de400d2f2eb`，Android `versionCode` 为 `366`。
- 开发分支为 `develop`。测试包名为 `org.goodtimecustom.android.test`，应用名称为「Goodtime 定制测试版」，使用 Android 调试签名。
- 本项目继续按 GPL-3.0 开源。原作者版权、[许可证](COPYING.md)、源码声明和应用内第三方开源许可均予以保留。

## 构建 Android 测试包

使用 JDK 21、Android SDK Platform 37.0 和 Android SDK Build-Tools 36.0.0。将 `JAVA_HOME` 指向 JDK 21，通过 `ANDROID_HOME` 或 `local.properties` 中的 `sdk.dir` 指定 SDK。仓库内的 Gradle Wrapper 使用 Gradle 9.9.0，首次构建需要下载依赖。

Windows PowerShell：

```powershell
.\gradlew.bat :androidApp:assembleFdroidDebug
```

macOS 或 Linux：

```sh
./gradlew :androidApp:assembleFdroidDebug
```

APK 位于 `androidApp/build/outputs/apk/fdroid/debug/androidApp-fdroid-debug.apk`。本轮使用上游的 `fdroid` 变体，其功能和界面遵循该变体。连接 Android 8.0（API 26）或更新版本的设备或模拟器后，可运行以下命令安装。

```sh
adb install -r androidApp/build/outputs/apk/fdroid/debug/androidApp-fdroid-debug.apk
```

## 定制记录

- **2026-12-04** 建立 Android 开发基线。设置独立测试包名和应用名称，同步基准性能配置生成器与进程恢复测试的目标包，并记录上游来源和构建方法。
- **2026-12-04** 在 Android 16（API 36）模拟器验证了与上游 F-Droid 版共存、应用启动、1 分钟倒计时、灭屏后收到结束通知，以及进程重启后统计页仍显示本次专注记录。

## 上游 Goodtime 项目说明

以下下载链接和截图来自上游项目。

[![CircleCI](https://dl.circleci.com/status-badge/img/circleci/LewpXfTpi3aS6boHLDYQoZ/4tBEiBM7ZB48VxfWj2qfHi/tree/dev.svg?style=svg)](https://dl.circleci.com/status-badge/redirect/circleci/LewpXfTpi3aS6boHLDYQoZ/4tBEiBM7ZB48VxfWj2qfHi/tree/dev) [![Crowdin](https://d322cqt584bo4o.cloudfront.net/goodtime/localized.svg)](https://crowdin.com/project/goodtime)

# [Goodtime](https://goodtime.tools/)
**A minimalist but powerful productivity timer designed to keep you focused and free of distractions.**

[<img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80">](https://play.google.com/store/apps/details?id=com.apps.adrcotfas.goodtime&utm_source=global_co&utm_medium=prtnr&utm_content=Mar2515&utm_campaign=PartBadge&pcampaignid=MKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1)
[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="80">](https://f-droid.org/packages/com.apps.adrcotfas.goodtime)
[<img src="docs/assets/store-badges/testflight_badge.png" alt="Get it on TestFlight" height="80">](https://testflight.apple.com/join/1sNBmwYc)

🧠 **Achieve Focus & Boost Productivity** - Simple, Private, Open-Source.

Goodtime is an indie open-source minimalist productivity timer - lightweight, ad-free and tracking-free.

Perfect for students needing a study timer, professionals seeking deep work and time management, and anyone fighting distractions and procrastination.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_en-US.png" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_en-US.png" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_en-US.png" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6_en-US.png" width="200">
</p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_en-US.png" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_en-US.png" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7_en-US.png" width="200">
</p>

## Features

### Productivity Modes

- 🍅 **Pomodoro Timer**: Work in structured focus sessions followed by short breaks to keep your mind sharp. Boost study efficiency.
- ☕ **Longer Breaks**: Take longer breaks after several pomodoro sessions to fully recharge and maintain a high level of productivity.
- ⏳ **Count-up Flow Timer**: Track your uninterrupted time and accumulate a break budget as you reach a flow state. Take a break when ready.

### Control & Time Tracking

- **Configurable Timer**: Match the timer to your preferred workflow. Pause, skip, or add extra time with intuitive swipe gestures.
- **Minimalist Design**: Clean interface helps you focus without distractions.
- **Detailed Statistics**: Track your accumulated focus time and quantify your productivity. Set a daily reminder and customize the start of the day/week.
- **Focus Protection**: Use Do Not Disturb mode during study sessions.

### Premium Features

- **Labels & Customization**: Assign colored labels, archive, and fully customize the timer display.
- **Pro Statistics**: Label-based visualization, manual session editing, and notes.
- **Backup & Export**: Keep your data safe and portable.
- **Advanced Alerts**: Screen flash, torch, and persistent notifications.


## Trouble with Goodtime getting killed by Android?
Different phone [OEMs](https://en.wikipedia.org/wiki/Original_equipment_manufacturer) (phone vendors) have an aggressive take towards apps that rely on background work and alarms to save some battery life.
It is recommended that you disable the battery optimization for this app in order to get accurate alarms.
In the worst case, if you still have issues, try to keep the phone plugged in and/or the screen on while working.

Read more about this topic on [www.dontkillmyapp.com](https://dontkillmyapp.com/)
