# Goodtime 定制测试版

Goodtime 定制测试版是基于 [Goodtime](https://github.com/adrcotfas/goodtime) 的非官方 Android 定制版，加入了专注时间线、色段详情卡片和定制应用图标。

## 下载 Android 测试版

[下载 APK](https://github.com/leos-desk/goodtime-custom/releases/download/v3.3.0-custom-preview.1/goodtime-custom-3.3.0-preview.1-android.apk) · [查看预发布说明](https://github.com/leos-desk/goodtime-custom/releases/tag/v3.3.0-custom-preview.1)

当前定制版为 `v3.3.0-custom-preview.1`，支持 Android 8.0（API 26）及以上。APK 使用调试签名，安装后显示为「Goodtime 定制测试版」，可以与原版并存。

## 定制功能

- **专注时间线**。番茄钟页面右侧从上到下显示当天已保存的专注记录，色段对应标签颜色，底部显示当日累计专注时长。一天的起点跟随应用的日开始时间设置。全屏与屏保采用同一布局，屏保开启时，时间线随计时器一起偏移。
- **提示卡片**。完成并保存一轮专注后，点按色段可查看标签名、起止时间、本次时长和该标签今日累计，卡片在 5 秒后自动收起。深炭灰底色搭配标签色圆点和左侧细线，文案沿用应用现有的语言包。
- **Android 图标**。保留原版沙漏的位置和大小，在图标最右侧加入贯穿上下的连续色条。

下图为 Android 模拟器中的时间线和卡片，以及测试机上的应用图标。界面截图使用演示用的专注记录。

<p>
  <img src="docs/assets/custom/focus-timeline.png" alt="番茄钟全屏页面，右侧按标签颜色显示专注时间线" width="240" />
  <img src="docs/assets/custom/session-tooltip.png" alt="点按色段后显示标签、起止时间、本次和今日时长" width="340" />
  <img src="docs/assets/custom/android-icon.png" alt="测试机上的定制图标，沙漏居中，右侧带连续色条" width="96" />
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

- **2026-12-05 · `v3.3.0-custom-preview.1`**。发布包含专注时间线、提示卡片和连续色条图标的 Android 预发布。已在 PKR110 真机验证安装、色段点击及 5 秒后收起，在模拟器验证全屏与屏保偏移，并抽查简体中文、英语、法语和阿拉伯语。
- **2026-12-04 · Android 开发基线**。设置独立测试包名 `org.goodtimecustom.android.test` 和应用名称，同步基准性能配置生成器与进程恢复测试的目标包。在 Android 16 模拟器验证与上游 F-Droid 版共存、应用启动、1 分钟倒计时、灭屏结束通知及进程重启后的统计记录。

## 上游与许可证

上游基线为 [Goodtime 3.3.0](https://github.com/adrcotfas/goodtime/releases/tag/3.3.0)，提交 `9b0f450cdacfc9b40a21270f25c20de400d2f2eb`，Android `versionCode` 为 `366`。定制开发分支为 `develop`。原版功能和官方分发渠道见 [上游项目说明](https://github.com/adrcotfas/goodtime/blob/3.3.0/README.md)。

本项目沿用 [GPL-3.0](COPYING.md)，保留原作者版权、源码许可声明及应用内第三方开源许可。
