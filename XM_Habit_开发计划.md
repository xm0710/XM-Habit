# XM Habit · 详细可执行开发计划

| 项 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 日期 | 2026-11-30 |
| 依据 | `XM_Habit_PRD.md`（需求基准）、`APP功能清单.md`、`页面结构与交互设计.md` |
| 工程路径 | `E:/Projects/SevenGridV2/00_Source` |
| 工具链 | JDK 17 `E:/DevTools/jdk-17`、Android SDK 35 `E:/DevTools/android-sdk`、Gradle 8.7 `E:/DevTools/gradle-8.7`、AGP 8.6.1 |
| 工作准则 | 每阶段结束必须编译通过并做阶段自检；不引入新依赖（除明确的 XML/资源）；保留原版 SQLite schema 兼容 |

---

## 0. 工程现状核对（计划基线）

已逐文件核对 `00_Source`，共 **22 个 Kotlin 文件 / 2434 行**，现状如下：

| 类别 | 文件 | 现状 | 计划动作 |
|---|---|---|---|
| 数据层 | `data/Models.kt` | 7 个数据类齐全，字段与 PRD 一致 | 保留，仅补 settings 键位说明 |
| 数据层 | `data/Database.kt` | 7 表 + 唯一索引齐全，`DB_VERSION=1`，`onUpgrade` 为删表重建 | 保留表结构；改库名/包名相关，升级策略加注释 |
| 数据层 | `data/Repository.kt` | CRUD 齐全，`cycleCheck` 为旧逻辑（atLeast 一键直达目标） | **改造 cycleCheck**、补 `weekStart` 强制周一 |
| 数据层 | `data/ImportExport.kt` | JSON + CSV ZIP 导入导出齐全 | **补导入校验**（来源/大小/结构） |
| 数据层 | `data/Prefs.kt` | 含 pin/biometric 等已废弃字段，`weekStart` 默认 6（周六） | 删除锁相关键；周起始日固定；补 defaultHome/quiet 等键 |
| UI | `ui/MainActivity.kt` | 5 页签英文标签；有 LockScreen 与 PaywallScreen 分支；深链 `sevengrid` | **改造**：中文化、删锁/付费、改深链、加 insets |
| UI | `ui/HomeScreen.kt` | 周网格已实现，需核对格子 alpha 与点击逻辑 | 改打卡交互与视觉、中文文案 |
| UI | `ui/TodayScreen.kt` / `StatsScreen.kt` / `ReviewScreen.kt` / `OnboardingScreen.kt` | 均已实现初版 | 中文化；统计去洞察/海报；复盘去提醒；补聚焦置顶 |
| UI | `ui/SettingsScreen.kt` | 60 处硬编码英文，含 Paywall/锁/自动备份/迁移入口 | **重点改造**：中文、删已移除入口、9 项入口 |
| UI | `ui/HabitEditorScreen.kt` | 字段齐全，24 处英文 | 中文化、数字校验 |
| UI | `ui/LockScreen.kt` / `ui/PaywallScreen.kt` | 存在 | **删除文件** |
| UI | `ui/Theme.kt` | 9 套主题，3 套带 `pro=true` | 去掉 pro 标志与付费限制 |
| widget | `widget/WeekWidgetProvider.kt` / `TodayWidgetProvider.kt` | 2 种已实现 | 中文化、改点击打卡、适配新包名 |
| widget | `widget/WidgetUpdater.kt` / `ReminderScheduler.kt` / `SevenGridTileService.kt` | 实现初版 | 改深链/包名；提醒总开关；QS Tile 中文 |
| util | `util/WeekUtils.kt` | 默认周六，`labels()` 用系统 Locale | **固定周一**；中文星期标签 |
| 资源 | `res/values/strings.xml` | 仅 4 条，app_name=SevenGrid | **扩充到 ~120 条中文字符串** |
| 资源 | `res/values-de/strings.xml` | 德文 | 保留（或按语言策略保留英/德） |
| 资源 | `res/layout/widget_*.xml`（4 个）+ `res/xml/widget_*_info.xml`（2 个） | 仅 Week/Today | **新增** Habit/Heatmap/Clock 的布局与 info |
| 构建 | `app/build.gradle.kts` | namespace/applicationId=`app.sevengrid.clone`，release 签名已配置但未验证 | 改包名与版本；验证签名 |

**硬编码英文规模**：约 180 处，重灾区 `SettingsScreen.kt`(60)、`MainActivity.kt`(28)、`HabitEditorScreen.kt`(24)。

---

## 1. 总体路线图

```
阶段 0  工程清理与品牌切换       ← 包名/应用名/删除废弃模块/签名验证
   ↓
阶段 1  数据层与领域逻辑改造     ← 固定周一/打卡逻辑/导入校验/Prefs
   ↓
阶段 2  中文化基础与全局框架     ← strings.xml/主题去 Pro/5 页签/insets
   ↓
阶段 3  核心页面（周网格+Today） ← 打卡交互/快捷编辑/格子视觉
   ↓
阶段 4  其余页面                 ← 统计/复盘/设置/习惯编辑器/引导/笔记
   ↓
阶段 5  桌面小组件 5 种          ← 新增 3 种 + 改造 2 种
   ↓
阶段 6  提醒/深链/QS Tile        ← 外部入口全打通
   ↓
阶段 7  联调验收与出包           ← AC 逐条验收/签名 APK/交付
```

**关键路径**：阶段 0 → 1 → 2 是所有后续工作的前提；阶段 3/4/5/6 在阶段 2 完成后可并行推进，但建议按序以确保编译稳定。

---

## 2. 阶段任务卡

### 阶段 0：工程清理与品牌切换

**目标**：把工程身份从 SevenGrid 切到 XM Habit，删除废弃模块，验证 release 签名可用。
**预计工作量**：0.5 天 | **依赖**：无 | **产出**：可编译的 `com.xm.habit` 空壳 + 已验证签名

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 0.1 改包名 | `app/build.gradle.kts`、`AndroidManifest.xml`、全部 `*.kt` 的 `package`/`import` 行 | `app.sevengrid.clone` → `com.xm.habit`（全量替换，含目录路径迁移 `java/app/sevengrid/clone` → `java/com/xm/habit`） | `./gradlew :app:compileDebugKotlin` 通过，无残留旧包名 |
| 0.2 改应用名与深链 | `AndroidManifest.xml`、`res/values/strings.xml` | `app_name` → `XM Habit`；`<data android:scheme="sevengrid">` → `xmhabit`；widget label 改中文 | 桌面名 XM Habit；adb 深链测试可唤起 |
| 0.3 删除付费/锁模块 | `ui/LockScreen.kt`、`ui/PaywallScreen.kt`（删文件）；`MainActivity.kt`、`SettingsScreen.kt`、`StatsScreen.kt`、`Theme.kt` | 删文件；删 `paywallOpen` 状态与分支；删 `unlocked` 分支；删 `onPaywall` 回调；`Palette.pro` 字段与判断全部移除 | 全局 grep `paywall\|Paywall\|LockScreen\|PRO\|pro=` 无残留 |
| 0.4 清理权限与依赖 | `AndroidManifest.xml`、`app/build.gradle.kts` | 删 `USE_BIOMETRIC` 权限；删 `androidx.biometric` 依赖 | 编译通过，Manifest 无生物识别权限 |
| 0.5 版本号规范化 | `app/build.gradle.kts` | `versionCode=1`、`versionName="1.0.0"` 确认（已改） | 配置正确 |
| 0.6 验证 release 签名 | `app/keystore.properties`、`app/keystore/sevengrid-release.jks` | 跑 `:app:assembleRelease`，用 `keytool -list` 与 `apksigner verify --print-certs` 核对签名指纹 | `BUILD SUCCESSFUL`；签名指纹匹配；APK 可 `adb install -r` 覆盖安装 |
| 0.7 阶段自检 | 全工程 | 安装到设备，确认启动不崩、5 页签可见、无锁屏/付费页 | 自检通过记录 |

> **风险提示**：0.1 批量替换包名时注意 `sevengrid_prefs`、`sevengrid.db` 等存储键名是否要一起改。建议保留存储键名不变以避免旧数据丢失（若需全新开始则一并改，见 §5 决策项 D1）。

---

### 阶段 1：数据层与领域逻辑改造

**目标**：把核心规则改为 PRD 口径（固定周一、点击累加、导入校验）。
**预计工作量**：1 天 | **依赖**：阶段 0 | **产出**：领域逻辑符合 PRD 的数据层

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 1.1 固定周一起点 | `util/WeekUtils.kt`、`data/Prefs.kt`、所有调用 `weekStart` 的 UI/widget 文件 | `WeekUtils.weekStart()` 固定返回 `DayOfWeek.MONDAY`；删除或废弃 `Prefs.weekStart`；`weekKey/dates/labels` 全部以周一为起点 | 任意周计算返回周一为首日；设置页不再写 week_start |
| 1.2 中文星期标签 | `util/WeekUtils.kt` | `labels()` 默认 `Locale.CHINESE`，输出「一…日」或「周一…周日」 | 网格列头显示中文 |
| 1.3 改造打卡逻辑 | `data/Repository.kt` `cycleCheck()` | atLeast 改为逐次 +1，到达 dailyTarget 后归零；atMost 按上限逐次 +1 后归零（允许超额时到 cap）；部分完成/超额开关影响计数 | 单测或手工验证：目标 8 点 8 次到 8、第 9 次回 0 |
| 1.4 补 import 校验 | `data/ImportExport.kt` + 新 `data/BackupValidator.kt`（可选） | 校验：JSON 结构含必需 key、来源标识 `app=xmhabit`（可在 toJson 写入 `app` 字段）、文件大小上限（如 10MB）、必需表存在；失败抛带中文原因的异常 | 非法/过大/残缺文件均提示且不写库 |
| 1.5 备份格式兼容 | `data/ImportExport.kt` | `toJson` 增写 `app="xmhabit"`、`version=2`；`fromJson` 兼容无 `app` 字段的旧备份（原版互通） | 旧备份可导入；新备份含标识 |
| 1.6 清理 Prefs 废弃键 | `data/Prefs.kt` | 删 `pin`、`biometricEnabled`；补 `defaultHome`、`showCountInGrid`、`focusPinEnabled` 等键（按需） | Prefs 无锁相关；新增键有默认值 |
| 1.7 数据一致性复核 | `data/Database.kt`、`Repository.kt` | 确认 7 表唯一索引齐全；`replaceAll` 事务包裹；导入后 `prefs.applyAll` 正确 | 唯一约束生效；导入失败不半写入 |
| 1.8 阶段自检 | — | 手工跑一遍：建习惯 → 点 8 次 → 归零 → 导出 JSON → 清空 → 导入恢复 | 数据往返一致 |

---

### 阶段 2：中文化基础与全局框架

**目标**：建立全中文文案体系，完成全局框架与主题去限制。
**预计工作量**：1 天 | **依赖**：阶段 1 | **产出**：全中文、无付费锁的框架

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 2.1 建立 strings.xml | `res/values/strings.xml` | 按 ~120 条中文字符串建 key（app_name、widget label、5 页签、设置 9 项、习惯字段、复盘三问、提示语、错误语、空状态等） | 覆盖所有 UI 文案；key 命名 `snake_case` |
| 2.2 全量替换硬编码 | `ui/*.kt`、`widget/*.kt`（约 180 处） | 每个 `Text("...")`/`label={Text("...")}` 改 `stringResource(R.string.xxx)`；动态文案用 `stringResource(id, arg)` | `grep -E 'Text\("'` 在 UI 文件中为 0 |
| 2.3 语言默认值 | `data/Prefs.kt`、`ui/MainActivity.kt` | `language` 默认 `zh`；`AppCompatDelegate.setApplicationLocales` 默认中文 | 首次启动为中文；切换语言仍可用 |
| 2.4 主题去 Pro | `ui/Theme.kt`、`ui/SettingsScreen.kt` | 删 `pro` 字段与所有 `if (p.pro)` 限制；9 套全可选 | 任意主题可切换，无解锁提示 |
| 2.5 全局框架 | `ui/MainActivity.kt` | 5 页签改中文「本周/今日/统计/复盘/设置」；内容区加 `systemBarsPadding()`+16dp 内边距；加滚动状态保存；删所有锁/付费分支 | 页签中文；不贴顶；切换保留滚动位置 |
| 2.6 动效基础 | `ui/Theme.kt` 或新增 `ui/Anim.kt` | 定义打卡 150ms 颜色渐变、弹窗 200ms 淡入的 `AnimationSpec` 常量 | 常量可用，页面接入待阶段 3 |
| 2.7 阶段自检 | — | 启动 App 浏览 5 页签，确认全中文、无付费/锁入口、不贴顶 | 自检通过 |

---

### 阶段 3：核心页面（周网格 + Today）

**目标**：实现 PRD 的核心打卡体验与格子视觉。
**预计工作量**：1 天 | **依赖**：阶段 2 | **产出**：核心可用

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 3.1 周网格视觉 | `ui/HomeScreen.kt` | 实现 alpha=`0.25+0.65×(count/target)`；完成/超额/休息/有笔记角标状态；当天列高亮；左侧 96dp 固定；7 列 40dp 圆角 | 7 种格子状态视觉可辨 |
| 3.2 打卡交互 | `ui/HomeScreen.kt` + `Repository.cycleCheck` | 点击调用新 cycleCheck；长按弹 QuickEditDialog；支持过去/未来补填 | 点击累加/归零正确；长按可编辑 |
| 3.3 快捷编辑弹窗 | `ui/HomeScreen.kt`（或拆 `QuickEditDialog.kt`） | 按习惯配置动态显示次数/数值/时长/笔记/休息日；一次保存落盘（check+measurement+note+skip） | 四类数据同时写入；保存后刷新 |
| 3.4 周导航与进度 | `ui/HomeScreen.kt` | `‹ / 周范围 / • / ›` 导航；本周 X/Y 达成进度；空状态文案 | 可回溯任意周；进度正确 |
| 3.5 Today 页 | `ui/TodayScreen.kt` | 只显未完成；打卡后移入「已完成」分组；聚焦置顶（开关）；空状态；勾选用新 cycleCheck | 与网格数据一致 |
| 3.6 动效接入 | `ui/HomeScreen.kt`、`ui/TodayScreen.kt` | 格子颜色 150ms 渐变、弹窗 200ms 淡入 | 过渡柔和无闪烁 |
| 3.7 阶段自检 | — | 按 AC-02/03/04/05/06/07/09 验收 | 全部通过 |

---

### 阶段 4：其余页面

**目标**：完成统计、复盘、设置、习惯编辑器、引导、笔记的 PRD 改造。
**预计工作量**：1.5 天 | **依赖**：阶段 2（可与阶段 3 并行，但共用 Repository 改动需协调）| **产出**：全页面完成

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 4.1 统计页 | `ui/StatsScreen.kt` | 保留近 8 周趋势、一致天数、心情趋势；**删**心情洞察文字与分享海报按钮及 `onPaywall` | 无 Pro 提示/海报；趋势正确 |
| 4.2 复盘页 | `ui/ReviewScreen.kt` | 三问+心情 1–5+历史列表；按 week_start_date 唯一；只能看过去周；删提醒入口；上周 focus 提示 | AC-10 通过 |
| 4.3 设置页 | `ui/SettingsScreen.kt` | 9 项入口（管理习惯/主题/周起始日展示/语言/提醒/数据/小组件/关于）；删应用锁/付费/自动备份/迁移入口 | 入口数正确；无已移除项 |
| 4.4 习惯编辑器 | `ui/HabitEditorScreen.kt` | 6 组字段中文；数字范围钳制（1–7 / 1–20）；复制/归档/恢复/删除操作 | AC-08 通过 |
| 4.5 引导页 | `ui/OnboardingScreen.kt` | 三步中文引导；默认中文；可跳过；默认提醒关闭 | AC-01 通过 |
| 4.6 笔记列表 | 新增 `ui/NotesScreen.kt`（可选） | 按日期倒序笔记条目；从网格角标进入 | 可浏览/编辑笔记 |
| 4.7 阶段自检 | — | 按 AC-01/08/10/11/19/20 验收 | 全部通过 |

---

### 阶段 5：桌面小组件（5 种全做）

**目标**：补齐 Habit/Heatmap/Clock 三种，改造现有 Week/Today。
**预计工作量**：1.5–2 天 | **依赖**：阶段 3（打卡逻辑） | **产出**：5 种可用小组件

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 5.1 改造现有 2 种 | `widget/WeekWidgetProvider.kt`、`TodayWidgetProvider.kt`、`res/layout/widget_week.xml`、`widget_today.xml` | 点击格子/条目直接打卡（发 PendingIntent 到新 BroadcastReceiver）；中文标签；alpha 视觉统一；每日计数开关 | 组件内点击可打卡 |
| 5.2 新增 Habit 组件 | 新增 `widget/HabitWidgetProvider.kt`、`res/layout/widget_habit.xml`、`res/xml/widget_habit_info.xml`；`AndroidManifest.xml` 注册 receiver | 单习惯 7 天，可配置选习惯；180×90dp 起；点击打卡 | 可添加、可配置、可打卡 |
| 5.3 新增 Heatmap 组件 | 新增 `widget/HeatmapWidgetProvider.kt`、`res/layout/widget_heatmap.xml`、`widget_heatmap_info.xml`；Manifest 注册 | 单习惯月度热力图；250×110dp 起；点击打开 App | 热力图随打卡刷新 |
| 5.4 新增 Clock 组件 | 新增 `widget/ClockWidgetProvider.kt`、`res/layout/widget_clock.xml`、`widget_clock_info.xml`；Manifest 注册 | 时钟 + 今日未完成；6 表盘、条形/方形；点击表盘开系统时钟 App；点击习惯打卡；250×212dp 起 | 表盘切换与跳转正常 |
| 5.5 组件通用能力 | `widget/WidgetUpdater.kt`、`data/Prefs.kt`、`res/values/strings.xml` | 30 分钟刷新；独立主题/跟随 App；透明度与明暗；显示计数开关；隐藏名称；尺寸缩放 | 通用开关生效 |
| 5.6 组件管理页 | `ui/SettingsScreen.kt` 的「小组件」子页 | 已放置组件管理 / 单独分配习惯入口；深链 `xmhabit://settings/widget-assign/<id>` | 可分配习惯 |
| 5.7 阶段自检 | — | 按 AC-15 验收 5 种组件 | 全部通过 |

> **注意**：Clock 组件的 6 种表盘是原版特色。若实现成本高，可与用户确认是否用「系统时钟 App + 未完成列表」简化（见 §5 决策项 D2）。

---

### 阶段 6：提醒、深链与 QS Tile

**目标**：打通所有外部入口，按 PRD 规则工作。
**预计工作量**：0.5 天 | **依赖**：阶段 1、5 | **产出**：外部入口完成

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 6.1 提醒总开关 | `widget/ReminderScheduler.kt`、`data/Prefs.kt`、`ui/SettingsScreen.kt` | 总开关默认关；关闭时不调度任何提醒；每习惯提醒时间生效；免打扰时段（起止相同则无效） | AC-17 通过 |
| 6.2 漏打卡提醒与引导 | `widget/ReminderScheduler.kt` | 漏打卡提醒；收不到时提示电池优化设置入口 | 通知可触发 |
| 6.3 深链 | `ui/MainActivity.kt`、`AndroidManifest.xml` | `xmhabit://habit/<id>` 打开编辑器；`xmhabit://settings/widget-assign/<id>` 打开组件分配 | AC-18 通过 |
| 6.4 QS Tile | `widget/SevenGridTileService.kt` | 点击打卡今日 / 打开周网格；中文标签 | 磁贴可用 |
| 6.5 文件导入 intent | `ui/MainActivity.kt`、`AndroidManifest.xml` | ACTION_VIEW 的 CSV/JSON 文件 → 导入流程 | AC-13/18 通过 |
| 6.6 阶段自检 | — | adb 测深链、文件分享、磁贴 | 全部可用 |

---

### 阶段 7：联调验收与出包

**目标**：逐条验收 PRD §8，产出可交付的 release APK。
**预计工作量**：1 天 | **依赖**：阶段 0–6 | **产出**：`02_Output/app-release-v1.0.0.apk`

| 任务 | 操作文件 | 具体动作 | 完成标准 |
|---|---|---|---|
| 7.1 功能验收 AC-01~20 | — | 按 PRD §8.1 逐条走查，记录结果 | 20 条全部通过或有明确豁免 |
| 7.2 UI/数据验收 | — | PRD §8.2/§8.3：insets/空状态/动效/a11y；导出→清空→导入往返；唯一约束 | 全部通过 |
| 7.3 构建发布验收 | `app/build.gradle.kts` | `assembleRelease`；校验包名/显示名/签名/版本；覆盖安装不丢数据 | PRD §8.4 通过 |
| 7.4 出包归档 | `02_Output/` | 拷贝 APK 为 `app-release-v1.0.0.apk`；记录签名指纹与构建日志 | 产物就位 |
| 7.5 文档更新 | `PROJECT_OVERVIEW.md`、`.workbuddy/memory/2026-11-30.md` | 更新进度状态；记录版本与签名信息 | 交接信息准确 |

---

## 3. 任务依赖关系

```
0.1 包名 ──→ 0.2 名称/深链 ──→ 0.3 删模块 ──→ 0.4 权限 ──→ 0.6 签名验证 ──┐
                                                                    │
1.1 周一起点 ──→ 1.3 cycleCheck ──→ 1.4 导入校验 ──→ 1.6 Prefs ───────┤
                                                                    │
2.1 strings ──→ 2.2 替换硬编码 ──→ 2.4 主题去 Pro ──→ 2.5 框架 ───────┤
                                                                    │
                  ┌─────────────────────────────────────────────────┤
                  ↓                                                 ↓
          3.x 核心页面 ──→ 5.x 小组件 ──→ 6.x 外部入口         4.x 其余页面
                  └──────────────────┬───────────────────────────────┘
                                     ↓
                              7.x 联调验收出包
```

**并行建议**：阶段 4（其余页面）与阶段 3（核心页面）在阶段 2 完成后可并行；阶段 5 依赖阶段 3 的打卡逻辑；阶段 6 依赖阶段 5 的组件 receiver。

---

## 4. 编译与验证命令（每阶段通用）

```bash
# 环境变量
export JAVA_HOME="E:/DevTools/jdk-17"
export ANDROID_HOME="E:/DevTools/android-sdk"
export GRADLE_USER_HOME="E:/DevTools/gradle-home"

# 编译调试包（每阶段结束跑）
"E:/DevTools/gradle-8.7/bin/gradle.bat" -p "E:/Projects/SevenGridV2/00_Source" :app:assembleDebug

# 编译发布包（阶段 0.6 与阶段 7.3）
"E:/DevTools/gradle-8.7/bin/gradle.bat" -p "E:/Projects/SevenGridV2/00_Source" :app:assembleRelease

# 签名验证
"E:/DevTools/jdk-17/bin/keytool.exe" -list -v -keystore "E:/Projects/SevenGridV2/00_Source/app/keystore/sevengrid-release.jks" -storepass "SevenGrid2026!"
apksigner verify --print-certs "E:/Projects/SevenGridV2/00_Source/app/build/outputs/apk/release/app-release.apk"

# 安装与深链测试
adb install -r <apk>
adb shell am start -a android.intent.action.VIEW -d "xmhabit://habit/new" com.xm.habit
```

---

## 5. 待决策项（实施前建议拍板）

| # | 决策项 | 默认方案 | 影响 |
|---|---|---|---|
| D1 | 改包名后旧数据是否保留 | **保留**存储键名 `sevengrid_prefs` / `sevengrid.db`，仅改应用包名 | 若一并改键名，旧 debug 包数据不会迁移（自用可接受） |
| D2 | Clock 组件 6 表盘实现深度 | 按 PRD 全做；若成本高可简化为「时钟 + 未完成列表」 | 影响阶段 5.4 工作量 |
| D3 | 免打扰时段与周复盘提醒 | 免打扰保留、周复盘提醒不做（PRD 待确认项） | 影响阶段 6.1 与 AC-17 |
| D4 | 英文/德文多语言是否保留 | 保留 `values-de`，中文为默认 | 若不保留，删 values-de 并固定中文 |
| D5 | 是否需要深色/OLED 主题预览 | 设置页做主题预览（PRD 已列） | 影响阶段 4.3 |

---

## 6. 交付清单

| 交付物 | 路径 | 阶段 |
|---|---|---|
| 可编译工程（包名 com.xm.habit） | `00_Source/` | 0 |
| 全中文 5 页签框架 | `00_Source/` | 2 |
| 5 种小组件 | `00_Source/app/src/main/java/com/xm/habit/widget/` | 5 |
| Release 签名 APK | `02_Output/app-release-v1.0.0.apk` | 7 |
| 构建日志 | `02_Output/build_release.log` | 7 |
| 验收记录 | `01_Analysis/验收记录.md`（可选） | 7 |

---

## 7. 风险与注意事项

1. **签名指纹固定**：阶段 0.6 验证后不要更换密钥库；后续每次更新必须用同一签名，否则无法覆盖安装。
2. **包 Migration**：从 `app.sevengrid.clone` 改 `com.xm.habit` 后，旧包不会被覆盖——若设备上装过旧包，需先卸载或保留双包。
3. **SQLite schema 兼容**：`onUpgrade` 当前为删表重建，若后续 schema 变更（DB_VERSION 提升），会清空用户数据——PRD 要求保留，实施时需改成真迁移。
4. **依赖不新增**：计划未引入新第三方库；Clock 表盘、热力图均用 Canvas/Compose 原生实现。
5. **编译环境**：Gradle 需要 `GRADLE_USER_HOME=E:/DevTools/gradle-home`，否则会重新下载依赖。
6. **不要照抄旧文档状态**：`PROJECT_OVERVIEW.md` 进度表与源码有出入，以本计划和源码实际为准。
