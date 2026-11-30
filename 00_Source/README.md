# SevenGrid（功能复刻版 · Android 源码工程）

这是对 `SevenGrid 1.5.5`（包名 `app.sevengrid`，Expo / React Native 应用）的**功能复刻**，用 Kotlin + Jetpack Compose 从零实现。目标是把原 App 的核心体验和数据格式还原出来，而不是复制它的代码、美术或商业服务。

## 本机工具链（已安装在 E 盘，2026-11-30）

| 组件 | 路径 | 版本 |
| --- | --- | --- |
| JDK (Temurin) | `E:\DevTools\jdk-17` | 17.0.21.1 |
| Android SDK | `E:\DevTools\android-sdk` | Platform 35 / Build Tools 35.0.0 / Platform Tools 37.0.3 |
| Gradle | `E:\DevTools\gradle-8.7` | 8.7 |
| Gradle 缓存 | `E:\DevTools\gradle-home` | — |

以上已写入用户级环境变量（`JAVA_HOME`、`ANDROID_HOME`、`ANDROID_SDK_ROOT`、`GRADLE_USER_HOME` 与 `PATH`），**新开终端即可生效**。

已验证编译成功，产物：

- `app/build/outputs/apk/debug/app-debug.apk`（18MB，可安装）
- 纯英文路径构建副本：`E:\DevTools\SevenGridClone`

> 本目录位于 `D:\桌面\...`，路径含中文字符；已在 `gradle.properties` 中开启 `android.overridePathCheck=true`。若 Android Studio 仍因中文路径报错，请改用 `E:\DevTools\SevenGridClone` 副本。

## 如何构建

1. 用 Android Studio（Ladybug 或更新版本）打开本目录。
2. 等待 Gradle 同步（需要能访问 Google Maven / Maven Central）。
3. 手机开启开发者选项与 USB 调试，运行 `app` 配置即可安装。
4. 命令行也可以：`./gradlew :app:installDebug`（Windows 用 `gradlew.bat`）。
5. 本机也可直接用已安装的 Gradle：`E:\DevTools\gradle-8.7\bin\gradle.bat -p E:\DevTools\SevenGridClone :app:assembleDebug`。

要求：JDK 17、Android SDK Platform 35、Gradle 8.7（wrapper 会自动下载）。

## 原版分析结论（复刻依据）

| 原版特性 | 本工程实现 |
| --- | --- |
| 周网格：行=习惯，列=一周 7 天；可配周起始日（默认周六） | `HomeScreen`，设置页可切换周起始日 |
| 点按格子打卡；长按填笔记 / 数值 / 时长 / 休息日 | `QuickEditDialog` |
| `atLeast` / `atMost` 目标方向、每日目标、部分完成计数、允许超额 | `Habit` 数据模型 + `Repository.cycleCheck` |
| Today 清单，只看今天未完成项 | `TodayScreen` |
| 习惯新建 / 编辑 / 复制 / 归档 / 删除 / 排序 | `HabitEditorScreen` + 管理页 |
| 周复盘三问 + 心情 1–5 | `ReviewScreen` |
| 按周统计、心情趋势 | `StatsScreen` |
| CSV / JSON 导入导出、备份恢复 | `ImportExport`，设置 → Data |
| 20+ 主题 / OLED 纯黑 | `Theme.kt` 中 9 套，含 Pro 标记 |
| 生物识别 / PIN 应用锁 | `LockScreen` |
| 每日提醒、免打扰时段 | `ReminderScheduler` + `ReminderReceiver` |
| 5 种桌面小组件 | 实现了周网格、Today 两种；其余在 Pro 页占位 |
| 快捷设置磁贴、深链 `sevengrid://habit/<id>` | `SevenGridTileService`、`MainActivity` |
| 双语 en/de | Android 资源切换（系统 / en / de） |
| Pro 内购、Sentry、RevenueCat、ML Kit 扫码 | **未接入**，源码工程中以占位说明呈现 |

## 数据表

与原始 SQLite 结构保持一致：`habits`、`checks`、`day_notes`、`day_skips`、`day_measurements`、`weekly_reviews`、`settings`。因此原版导出的 CSV（ZIP 包）经字段名对齐后可以作为导入参考；本工程的 JSON 备份也可直接恢复。

## 目录

```
app/src/main/java/app/sevengrid/clone/
  data/      模型、SQLite、Repository、偏好、导入导出
  util/      周计算
  widget/    桌面小组件、提醒、快捷磁贴
  ui/        Compose 页面与主题
app/src/main/res/   Manifest 资源、widget 布局、主题、字符串
```

## 与原版的差异

- 不依赖 Expo / Hermes / React Native，因此不需要 JS bundle 和原生 `.so`。
- 没有实现原版的付费购买、崩溃上报、云更新、邮件迁移流程。
- 小组件只做了周网格和 Today 两种，热力图与时钟属于后续可扩展项。
- 界面为功能等价实现，并非像素级还原。
