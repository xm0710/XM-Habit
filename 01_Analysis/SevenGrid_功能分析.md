# SevenGrid 1.5.5 解包分析

## 基本信息
- 包名 `app.sevengrid`，versionCode 87，Expo SDK 54 / React Native 新架构 / Hermes 字节码（HBC v96）
- 作者 byteside（德国独立开发者 Stefan），平台 iOS + Android，语言 en / de，仅竖屏
- 三个 Split APK：`base.apk`（Dex、资源、`assets/index.android.bundle` 约 6MB）、`arm64_v8a`（19 个 .so，含 Hermes、Reanimated、expo-sqlite）、`xxhdpi`（高密度资源）

## 技术栈证据
- `assets/app.config` / `app.manifest`：Expo Router、expo-sqlite、expo-font、expo-localization、expo-secure-store、expo-local-authentication、expo-notifications、expo-updates（已禁用）、Sentry、RevenueCat 内购、react-native-android-widget
- 原生模块：`sevengridwidgets`、`sevengridreminderaction`、`sevengridmidnightalarm`、`sevengridwidgetclock`、`sevengridqstile`
- 权限：通知、生物识别、振动、开机自启、前台服务、Google Play 账单；明确禁止读取外部存储

## 功能清单（从路由、字符串表、SQL 迁移、Manifest 还原）

### 页面路由
`/`（周网格）、`/quick-edit`、`/habit/[id]`、`/habit/new`、`/note/[id]`、`/notes`、`/stats`、`/stats/share`、`/weekly-review`、`/onboarding`、`/paywall`、`/settings/*`（about、app-lock、archived、data、feedback、how-it-works、interaction、language、legal、licenses、manage、reminders、themes、week-start、widget、widget-assign）、`/whats-new`、`/share/[id]`

### 核心交互
- 周网格：行=习惯、列=一周 7 天；默认周六→周五，周起始日可配置；点击格子循环打卡；长按可写笔记、填数值/时长、设休息日
- 目标方向 `atLeast`（每周至少 N 天）/ `atMost`（每周至多 N 天）；每日目标/上限、部分完成是否计入周目标、是否允许超额计数
- Today 清单：只看今天仍未完成的习惯，可直接勾选；与周网格可切换默认首页
- 习惯字段：名称、颜色、图标、排序、周目标、cue 情境、identity 身份宣言、提醒时间（可按星期几区分）、免打扰时段、归档
- 周复盘：三问（went well / didn't work / next week focus）+ 心情 1–5，周五提醒，历史可回顾
- 统计：按习惯的趋势、一致天数、心情洞察、分享图片海报
- 数据：JSON / CSV 导出、按文件夹备份与恢复、自动备份、从其他 App 迁移（邮件发送文件）
- 小组件 5 种：Week、Habit、Today、Heatmap、Clock（含系统闹钟，点击打开时钟 App）
- 主题：20+，包含 OLED 纯黑；Pro 解锁；widget 主题可独立于 App
- 应用锁（生物识别 / PIN）、通知提醒、快捷设置磁贴、深链 `sevengrid://`
- 明确的产品理念：**无 streak、无压力、无广告**；另有 "Streak Graveyard" 网页

### 数据表（SQLite）
`habits`、`checks`（habit_id + date 唯一）、`day_notes`、`day_skips`、`day_measurements`（value / duration_seconds）、`weekly_reviews`（week_start_date 唯一）、`settings`

## 复刻范围说明
源码工程 `SevenGridClone/` 覆盖了上述核心数据模型、周网格、打卡状态机、Today、习惯管理、周复盘、统计、导入导出、主题、应用锁、提醒、两种小组件、快捷磁贴与深链。未复刻：内购计费、Sentry/分析、远程更新、邮件迁移流程、Heatmap/Clock 小组件（在 Pro 页面占位）、像素级 UI 还原。

详细过程文件：`AndroidManifest.txt`（解码后的 Manifest）、`app_config_pretty.json`（Expo 配置）、`bundle_strings_exact.txt`（Hermes 精确字符串表，48942 条）、`index_disasm.txt`（76MB 反汇编）、`base/`、`arm64/`、`xxhdpi/`（解包目录）。
