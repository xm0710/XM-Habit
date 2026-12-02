# XM Habit · 每周习惯追踪

> 一个不制造压力的习惯追踪器：以「周」为单位看进度，而不是用连续天数逼你。纯本地存储、无账号、无广告、无网络依赖（除可选的检查更新）。⚠️本应用由开发者借助 AI 工具独立完成，仅用于学习 Android 开发及 AI 辅助编程流程，不用于任何商业用途。⚠️

Kotlin + Jetpack Compose 原生 Android 应用，包含 5 种桌面小组件、贡献图风格热力图统计、4 套主题与完整的中文界面。

---

## 目录

- [核心设计理念](#核心设计理念)
- [功能特性](#功能特性)
- [技术栈](#技术栈)
- [项目结构](#项目结构)
- [快速开始](#快速开始)
- [构建与签名（重要）](#构建与签名重要)
- [线上更新配置](#线上更新配置)
- [测试](#测试)
- [版本历史](#版本历史)
- [文档索引](#文档索引)
- [已知边界](#已知边界)
- [许可证](#许可证)

---

## 核心设计理念

绝大多数习惯 App 用「连续打卡天数（streak）」驱动用户，断一天就归零，制造焦虑。本项目刻意反其道而行：

- **以周为单位衡量**：目标是「每周至少 N 天」，某天没做不叫失败，周内补回来就行。
- **允许休息日**：可设固定跳过日，跳过不计入失败。
- **允许超额**：单日可超过目标值（如「喝水 8 杯」做到 11 杯也记录）。
- **无 streak、无红叉、无惩罚**：界面里没有一处因为你没做而变红的元素。

---

## 功能特性

### 打卡与追踪

| 功能 | 说明 |
|---|---|
| 周网格打卡 | 7 列（周一至周日）× 习惯行，点击格子循环推进计数，长按记录精确秒数 |
| 目标方向 | 「每周至少 N 天」或「每周至多 N 天」双向目标 |
| 每日目标与部分完成 | 单日目标可设置 >1（如 8 杯水），支持部分完成计入天数 |
| 跳过日 | 固定休息日与临时跳过，跳过不计入失败 |
| 快速记录 | 长按格子输入精确数值 + 备注 |
| 情绪与笔记 | 每日心情、习惯级笔记、周复盘笔记 |

### 统计

| 功能 | 说明 |
|---|---|
| 热力图 | GitHub 贡献图风格的方块矩阵，近一个月（5 周 × 7 天），5 级绿色深浅表示完成度 |
| 格子交互 | 点击格子显示当天日期与次数，选中格带白色描边 |
| 周累计 | 按周累加实际次数（不是只数天数），配进度条 |
| 达成周数 | 显示近一个月内达成周目标的周数 |

### 桌面小组件（5 种）

| 组件 | 内容 |
|---|---|
| 周网格 | 7 列 × 最多 5 个习惯，带 7 点进度指示 |
| 单习惯 | 单习惯的整周网格 |
| 热力图 | 近 5 周贡献图 |
| 今日清单 | 今日待办习惯列表，点击直接打卡 |
| 时钟 | 时间 + 未完成习惯，3 种表盘样式 |

所有小组件跟随 App 当前主题配色，点击即打卡（无需打开 App）。

### 主题与外观

4 套主题，切换即时生效，小组件同步更新：

| 主题 | 背景 | 主色 |
|---|---|---|
| 原版深墨 | `#10181D` | 青绿 `#1DC7B7` |
| 暖白奶油 | `#FBF4E6` | 赤陶 `#C2683C` |
| 自然绿 | `#F3F6F0` | 苔绿 `#4E7A4E` |
| 少女粉 | `#FFF5F8` | 柔粉 `#E86FA0` |

字体使用 Inter（正文）与 JetBrains Mono（数字/等宽标记）。

### 数据与隐私

- **纯本地存储**：SQLite + SharedPreferences，没有任何账号、云端、埋点上报。
- **导入导出**：完整数据 JSON 导出与导入，换机不丢数据。
- **提醒**：本地通知，可设每日提醒时间。
- **可选联网**：仅「检查更新」会访问网络，未配置更新源时完全不联网。

---

## 技术栈

| 项 | 版本 / 说明 |
|---|---|
| 语言 | Kotlin 2.0.20 |
| UI | Jetpack Compose（BOM 2024.09.03）+ Material 3 |
| 构建 | AGP 8.6.1 · Gradle 8.7 · Kotlin DSL |
| 存储 | SQLite（原生 `SQLiteOpenHelper`，无 Room）+ SharedPreferences |
| 日期时间 | `java.time` + core library desugaring（兼容 minSdk 24） |
| 小组件 | AppWidgetProvider + RemoteViews |
| 网络 | `HttpURLConnection` + `DownloadManager`（无第三方库） |
| 测试 | JUnit 4，150 个单元测试 / 16 个测试类 |
| SDK | compileSdk 35 · targetSdk 35 · minSdk 24（Android 7.0+） |

项目**不引入** OkHttp、Retrofit、Gson、Room、Hilt 等常见依赖——所有能力用平台原生 API 实现，APK 体积约 12MB。

---

## 项目结构

```
SevenGridV2/
├── 00_Source/                      Android 工程（Gradle 根）
│   ├── app/
│   │   ├── src/main/
│   │   │   ├── java/com/xm/habit/
│   │   │   │   ├── data/           Repository · SQLite · Prefs（数据层）
│   │   │   │   ├── domain/         纯逻辑：周计算 · 打卡规则 · 热力图 · 版本比对
│   │   │   │   ├── ui/             Compose 页面：周网格 · 今日 · 统计 · 设置 · 编辑器 · 主题
│   │   │   │   ├── widget/         5 种小组件 Provider + 共用样式 + 打卡 Receiver
│   │   │   │   └── util/           提醒 · 导入导出 · 更新下载
│   │   │   ├── res/                字符串（中/英）· 字体 · 主题资源 · widget 布局
│   │   │   └── AndroidManifest.xml
│   │   ├── src/test/               12 个测试类 / 110 个单元测试
│   │   └── build.gradle.kts
│   ├── gradlew / gradlew.bat
│   └── gradle/
├── 01_Analysis/                    原始安装包解包分析（Manifest · Expo 配置 · 字符串表）
├── 02_Output/                      已签名 APK 产物（各版本）
├── XM_Habit_PRD.md                 产品需求文档
├── XM_Habit_开发计划.md             开发计划与阶段划分
├── APP功能清单.md                   功能清单
├── 页面结构与交互设计.md             页面与交互设计
├── 开发验收报告.md                  逐阶段验收记录与版本变更
├── GitHub注册与更新配置指南.md       注册 GitHub 并配置线上更新的完整步骤
└── PROJECT_OVERVIEW.md             项目总览
```

> `03_Recycle/`（约 75MB 反汇编中间产物）与密钥文件已在 `.gitignore` 中排除，不入库。

---

## 快速开始

### 环境要求

- JDK 17
- Android SDK Platform 35 + Build-Tools 35.0.0
- 无需安装 Gradle（仓库自带 Wrapper）

### 构建

```bash
cd 00_Source

# macOS / Linux
./gradlew :app:assembleDebug

# Windows
gradlew.bat :app:assembleDebug
```

产物：`00_Source/app/build/outputs/apk/debug/app-debug.apk`

首次构建需要联网下载 Gradle 与依赖，耗时较长；后续增量构建较快。

### 安装

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 构建与签名（重要）

本项目有两个**必须保持不变**的构建参数，改动会导致旧版本无法覆盖升级：

| 参数 | 当前值 | 说明 |
|---|---|---|
| `applicationId` | `app.sevengrid.clone` | 安装身份。改动 = 变成另一个 App，旧版需手动卸载 |
| 签名密钥 | `~/.android/debug.keystore` | Release 构建也使用 debug 签名，以与本机历史安装保持一致 |

```kotlin
// app/build.gradle.kts
android {
    namespace = "com.xm.habit"        // 源码包名，可与 applicationId 不同
    defaultConfig {
        applicationId = "app.sevengrid.clone"
        versionCode = 7
        versionName = "1.14.0"
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")  // 见下方说明
            isMinifyEnabled = false
        }
    }
}
```

**关于签名：** 仓库内不包含任何密钥文件（`.gitignore` 已排除 `*.jks` / `keystore.properties`）。出于「个人自用 + 可覆盖历史安装」的目的，release 构建当前指向 debug 签名配置。

如果你要把这个项目用于正式发布（上架应用商店），必须：

1. 自行生成正式 release keystore，**不要**把密钥或密码提交到仓库；
2. 通过 `keystore.properties`（本地文件，已在 `.gitignore` 中）读取凭据；
3. 把 `release.signingConfig` 改回你的正式签名配置；
4. 注意：更换签名后**无法**覆盖旧安装，用户需卸载重装。

---

## 线上更新与发版

应用内置「检查更新」：读取 GitHub Releases，发现更高版本后在后台下载 APK，完成后弹出系统安装界面。

**更新源已锁定**为 `xm0710/XM-Habit`（`UpdateChecker.REPO` 常量），用户无需也无法填写。
检查范围包含 **beta 预发布版本**——`/releases/latest` 不返回预发布，因此改用 `/releases?per_page=20` 列表取版本号最高且带 APK 的条目。

### 发版流程（已自动化）

> ⚠️ **推送 tag 就等于发布**（会立刻生成公开 Release）。未敲定正式版前，版本号只能按 `beta 1 → beta 2 → …` 递增；推 tag 前请先确认版本号。

推送 tag 即触发 `.github/workflows/release-apk.yml`：自动创建 Release 并把同名 APK 作为附件上传，`beta` 标签自动标记为预发布。

```bash
# 1. 改版本号后出包（产物放 02_Output，命名必须与 tag 一致）
#    versionName "1.16.0 beta 2"  →  02_Output/app-release-v1.16.0-beta2.apk
# 2. 提交
git add -A && git commit -m "..."
git push origin main
# 3. 打 tag 推送（这一步会触发自动发布）
git tag v1.16.0-beta2 && git push origin refs/tags/v1.16.0-beta2
```

命名约定：**tag 名 = APK 文件名去掉 `app-release-` 前缀**。对不上时工作流会直接失败并列出可用 APK。

| 约定 | 示例 |
|---|---|
| tag | `v1.16.0-beta2` |
| APK 文件名 | `02_Output/app-release-v1.16.0-beta2.apk` |
| `versionName` | `1.16.0 beta 2` |
| Release 类型 | 含 `beta` → 预发布；否则为 latest |

详细的 GitHub 注册步骤见 [GitHub注册与更新配置指南.md](GitHub注册与更新配置指南.md)。

**Android 平台限制：** 普通应用无法真正「静默安装」。本实现做到静默下载，安装环节系统会弹出确认框，需用户点一次「安装」。这是系统安全机制，无法绕过（除非 root）。

---

## 测试

```bash
cd 00_Source

# 全量单元测试
./gradlew :app:testDebugUnitTest

# Windows
gradlew.bat :app:testDebugUnitTest
```

当前：**150 个测试 / 16 个测试类 / 0 失败 / 0 跳过**。

测试覆盖范围：

| 测试类 | 覆盖内容 |
|---|---|
| `Phase0ConfigTest` | 构建配置、包名、版本、签名、权限声明 |
| `CheckLogicTest` | 打卡计数规则、部分完成、超额、跳过 |
| `WeekUtilsTest` | 周起算日、周切换、日期序列 |
| `RepositoryTest` | 数据存取、级联删除、导入导出 |
| `HeatmapDataTest` | 热力图矩阵生成、周累计 |
| `WidgetTest` | 5 种小组件构建与点击绑定 |
| `LocalizationTest` | 中英文资源完整性、主题字符串 |
| `OtherPagesTest` | 各页面结构与交互接线 |
| `UserFeedbackFixTest` | 历次用户反馈的回归防护 |
| `FourThemesTest` | 4 套主题配色与小组件主题字段 |
| `OriginalUiTest` | 原包字体/配色溯源验证 |
| `UpdateTest` / `StyleAndUpdateUiTest` | 版本比对、Release JSON 解析、更新 UI 接线 |
| `WidgetRedesignTest` | 小组件逐格打卡、圆角位图、尺寸与内容对齐 |
| `AppSettingsTest` | 习惯快捷编辑入口、更新源锁定、桌面名别名、beta 版本策略 |
| `SectionsReworkTest` | 连胜算法、复盘入口移除、统计银行卡卡片、今日日期同步与滑动打卡 |

测试为**源码级静态验证 + 纯逻辑单元测试**（无 Robolectric / 仪器测试），因此在无模拟器环境也能全量运行。

---

## 版本历史

| 版本 | versionCode | 主要变更 |
|---|---|---|
| v1.16.0 beta 3 | 12 | 设计变量落地（尺寸/间距/同心圆角）；小组件顶栏进 App + 字号 + 滑动 + 主题文字色；底栏重做 + 逐层返回；滑块常驻与完成反馈；设置页重做；图标 48 个；应用名 8 预设 + 自定义 |
| v1.16.0 beta 2 | 11 | 发版自动化：推 tag 自动建 Release 并上传 APK；修复 beta 版收不到更新 |
| v1.16.0 beta 1 | 10 | 本周页去复盘入口改显式进度；统计改银行卡卡片+详情热力图；修复主题切换不即时生效；今日页日期同步+滑动验证打卡 |
| v1.15.0 beta 1 | 9 | 小组件重做（圆角格+逐格打卡）；本周页快捷编辑；更新源锁定；桌面名可切换 |
| v1.14.0 | 7 | 按参考图重做周网格/Today/设置页；修复主题切换无反馈；新增线上更新 |
| v1.13.0 | 6 | 主题精简为 4 套并新增少女粉；5 种小组件按原版视觉改造并跟随主题 |
| v1.12.0 | 5 | 导入原包字体（Inter / JetBrains Mono）与原版配色 |
| v1.11.0 | 4 | 版本号归位（与 v1.2.0 同代码） |
| v1.2.0 | 3 | 修复文字消失、热力图交互、月份范围、紧凑排版、移除复盘、小组件交互 |
| v1.1.0 | 2 | 6 项装机反馈修复：颜色/图标选中态、周累计、字段说明、跳过引导、热力图重做 |
| v1.0.0 | 1 | 首个完整版本 |

完整记录见 [开发验收报告.md](开发验收报告.md)。

---

## 文档索引

| 文档 | 内容 |
|---|---|
| [XM_Habit_PRD.md](XM_Habit_PRD.md) | 产品需求文档：目标用户、场景、功能规格 |
| [XM_Habit_开发计划.md](XM_Habit_开发计划.md) | 8 个阶段的开发计划与验收标准 |
| [APP功能清单.md](APP功能清单.md) | 功能条目清单 |
| [页面结构与交互设计.md](页面结构与交互设计.md) | 页面结构、跳转关系、交互细节 |
| [开发验收报告.md](开发验收报告.md) | 逐阶段验收结果与每轮反馈修复记录 |
| [GitHub注册与更新配置指南.md](GitHub注册与更新配置指南.md) | GitHub 注册、推送、发版、更新配置全流程 |
| [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) | 项目总览与技术决策 |

---

## 已知边界

诚实说明几处实现限制：

1. **小组件格子无圆角**：Android 的 `RemoteViews` 无法给 `TextView` 背景动态着色同时保留圆角（`setColorFilter` 仅对 `ImageView` 生效）。因此小组件格子为纯色方块——配色与粗勾忠实原版设计，圆角仅在 App 内可用。
2. **不含仪器测试**：项目在无 Android 模拟器环境下开发完成，测试为源码静态断言 + 纯逻辑单元测试。UI 视觉效果需装机确认。
3. **数据无云端同步**：设计上刻意不做账号体系，跨设备迁移依赖手动导入导出。
4. **热力图范围**：固定近一个月（5 周），不支持自定义时间跨度。

---

## 许可证

[MIT License](LICENSE) © 2026 xm0710

> 说明：本项目的界面设计语言参考了 SevenGrid 的公开截图与设计语言，代码为独立的 Kotlin / Compose 实现，未包含原应用的任何代码或反编译产物（`01_Analysis/` 下的分析文档仅作设计参考，`03_Recycle/` 反汇编中间产物未入库）。
