# Goodtime-L

Goodtime-L 是基于 Goodtime 开发的非官方专注计时应用，支持 Android 和 Windows。名字取自 Goodtime Line，L 代表番茄钟页面上的专注时间线。[上游 Goodtime](https://github.com/adrcotfas/goodtime)

## 下载 Goodtime-L 3.3.22

[Windows x64 MSI](https://github.com/leos-desk/goodtime-L/releases/download/v3.3.22/Goodtime-L-3.3.22.msi) · [Android LAN APK](https://github.com/leos-desk/goodtime-L/releases/download/v3.3.22/Goodtime-L-3.3.22-Android-LAN.apk) · [发行说明](https://github.com/leos-desk/goodtime-L/releases/tag/v3.3.22)

Android APK 支持 Android 8.0（API 26）及以上，可与原版 Goodtime 共存。Android 9 及以上使用新的 Goodtime-L 正式证书，Android 8.x 使用同一 APK 中的历史签名兼容旧版安装。Android 和 Windows 可以在同一局域网配对并同步已保存的记录、标签和方案。

## 为什么做 Goodtime-L

我想在番茄钟页面上直接看到一天里哪些时段用来专注，以及每一轮投入是怎样累积起来的。看到时间线逐段填充，能更直观地感受到已经完成的事，积累成就感。回顾一天的专注分布，也能帮助自己调整节奏、主动安排下一段时间，并获得继续专注的动力。

## 定制功能

### 专注时间线

番茄钟页面右侧从上到下显示当天已保存的专注记录，色段对应标签颜色，底部显示当天累计专注时长。一天的起点跟随应用的日开始时间设置。全屏与屏保采用同一布局。屏保开启且计时运行时，时间线在竖屏和横屏下都会左右微移，让较长的色段也能换到不同的像素列。

<p align="center">
  <img src="docs/assets/custom/focus-timeline.png" alt="番茄钟全屏页面，演示时间线含四种标签颜色和空心暂停段，累计专注 6 小时 30 分钟" width="280" />
  <br />
  <sub>演示数据 · 7 轮专注 · 累计 6 小时 30 分钟</sub>
</p>

### 提示卡片

完成并保存一轮专注后，点按色段可查看标签名、起止时间、本次时长和该标签今日累计。卡片在 5 秒后自动收起，使用深炭灰底色、标签色圆点和左侧细线，文案沿用应用现有的语言包。

<p align="center">
  <img src="docs/assets/custom/session-tooltip.png" alt="点按色段后显示标签、起止时间、本次和今日时长" width="480" />
</p>

### Android 图标

沙漏保留原版的位置和大小，右侧用一条从上到下的连续色条呼应专注时间线。

<p align="center">
  <img src="docs/assets/custom/android-icon.png" alt="Goodtime-L 高清图标，居中的沙漏与右侧连续色条" width="288" />
</p>

## 从源码构建

项目沿用 Kotlin Multiplatform、Compose Multiplatform 和 Gradle。使用 JDK 21、Android SDK Platform 37 和 Android SDK Build-Tools 36.0.0。将 `JAVA_HOME` 指向 JDK 21，通过 `ANDROID_HOME` 或 `local.properties` 中的 `sdk.dir` 指定 Android SDK。Gradle Wrapper 使用 Gradle 9.9.0，首次构建需要下载依赖。

Windows PowerShell

```powershell
.\gradlew.bat :androidApp:assembleFdroidDebug
```

macOS 或 Linux

```sh
./gradlew :androidApp:assembleFdroidDebug
```

APK 位于 `androidApp/build/outputs/apk/fdroid/debug/androidApp-fdroid-debug.apk`。连接 Android 设备或模拟器后，可用 ADB 安装。

```sh
adb install -r androidApp/build/outputs/apk/fdroid/debug/androidApp-fdroid-debug.apk
```

## 定制记录

- **2026-12-05 · `v3.3.0-l-preview.3`**。保存每次暂停和恢复的时间。专注段显示实心标签色，暂停段显示同色空心描边，单侧为 1 px。在 PKR110 上色段总宽为 9 px。暂停时长不计入专注统计。旧记录只有暂停总时长时，用标签色空心描边标记暂停位置未知，并保留原有统计。提示卡片支持点按关闭和 180 毫秒淡出。
- **2026-12-05 · `v3.3.0-l-preview.2`**。发布名为 Goodtime-L 的 Android APK。时间线、当日累计时长和提示卡片随屏保动画横向偏移。在 Android 模拟器的竖屏和横屏下，以 3 小时模拟专注记录验证了长色段离开原像素列，并复测了色段点击和卡片自动收起。
- **2026-12-05 · 更名 Goodtime-L**。更新项目名称、Android 启动器显示名称和 README。
- **2026-12-05 · `v3.3.0-custom-preview.1`**。发布包含专注时间线、提示卡片和连续色条图标的 Android 预发布。已在 PKR110 真机验证安装、色段点击及 5 秒后收起，在模拟器验证全屏与屏保偏移，并抽查简体中文、英语、法语和阿拉伯语。
- **2026-12-04 · Android 开发基线**。设置独立测试包名 `org.goodtimecustom.android.test` 和应用名称，同步基准性能配置生成器与进程恢复测试的目标包。在 Android 16 模拟器验证与上游 F-Droid 版共存、应用启动、1 分钟倒计时、灭屏结束通知及进程重启后的统计记录。

## 上游与许可证

上游基线为 [Goodtime 3.3.0](https://github.com/adrcotfas/goodtime/releases/tag/3.3.0)，提交 `9b0f450cdacfc9b40a21270f25c20de400d2f2eb`，Android `versionCode` 为 `366`。定制开发分支为 `develop`。原版功能和官方分发渠道见 [上游项目说明](https://github.com/adrcotfas/goodtime/blob/3.3.0/README.md)。

本项目沿用 [GPL-3.0](COPYING.md)，保留原作者版权、源码许可声明及应用内第三方开源许可。
