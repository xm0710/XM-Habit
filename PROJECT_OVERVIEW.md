# SevenGridV2 — 项目总览（XM Habit）

> 整理时间：2026-11-30
> 新项目位置：`E:\Projects\SevenGridV2`（全英文路径，规避 AGP 中文路径问题）
> 当前 App：`XM Habit` / 包名 `app.sevengrid.clone` / 版本 1.1.0 (versionCode 2)
> 包名改回原版 + debug 签名，确保可直接覆盖旧安装（源码包名/R 类仍为 com.xm.habit）
> 定位：个人自用的每周习惯追踪 App，本地存储、无付费、无广告、无应用锁

## 目录结构

```
E:\Projects\SevenGridV2\
├── 00_Source\      Android 工程主体（Kotlin + Compose + SQLite）
│   ├── app/src/main/java/com/xm/habit/   22+ 源码文件（data/domain/ui/widget/util）
│   ├── app/src/test/java/com/xm/habit/   8 个测试类 / 76 个单元测试
│   └── app/keystore/                     旧 release 密钥库（现改用 debug 签名以覆盖旧包）
├── 01_Analysis\    解包分析文档（功能分析、Manifest、Expo 配置、精确字符串表）
├── 02_Output\      构建产物：app-release-v1.1.0.apk（可覆盖安装，12MB）
├── 03_Recycle\     大体积分析中间件（暂留不删）
├── APP功能清单.md           定稿功能需求
├── 页面结构与交互设计.md     定稿交互设计
├── XM_Habit_PRD.md          产品需求文档（v1.0）
└── XM_Habit_开发计划.md      8 阶段开发计划（已全部执行）
```

## 当前进度：全部完成 ✅

按 `XM_Habit_开发计划.md` 的 8 个阶段已全部实施，每阶段均添加并运行了单元测试：

| 阶段 | 内容 | 状态 |
|---|---|---|
| 0 | 品牌切换：包名 com.xm.habit、应用名 XM Habit、深链 xmhabit、删付费/锁模块、release 验签 | ✅ |
| 1 | 数据层：固定周一起点、中文星期、打卡逐次累加、导入校验、Prefs 清理 | ✅ |
| 2 | 中文化：strings.xml 全量中文、UI 无英文硬编码、主题去 Pro、默认中文 | ✅ |
| 3 | 核心页面：格子渐变动画、超额边框、笔记角标、Today 聚焦置顶 | ✅ |
| 4 | 其余页面：笔记列表、统计去洞察/海报、复盘三问、编辑器校验 | ✅ |
| 5 | 小组件 5 种全做：Week/Today/Habit/Heatmap/Clock + 组件内打卡 | ✅ |
| 6 | 外部入口：免打扰、深链 widget-assign、QS Tile 打卡、文件导入 intent | ✅ |
| 7 | 全量测试 65 个全过 + release 出包 + 验签 | ✅ |
| 反馈 | 装机后 6 项修复（覆盖升级/选中反馈/累计次数/问号提示/引导简化/热力图统计）| ✅ |

## 功能实现状态

| 需求 | 状态 |
|---|---|
| 周网格（固定周一）+ 点击累加 / 长按编辑 / 回溯补填 | ✅ |
| 目标规则（至少/至多、每日次数、部分完成计入、超额） | ✅ |
| 休息日仅视觉标记，周目标仍按 7 天 | ✅ |
| 格子颜色深浅 + 150ms 渐变动画 + 超额边框 | ✅ |
| Today 清单 + 聚焦置顶 | ✅ |
| 习惯管理（新建/编辑/复制/排序/归档/删除） | ✅ |
| 周复盘三问 + 心情 1-5 + 历史 | ✅ |
| 统计（趋势 + 一致天数 + 心情趋势） | ✅ |
| 笔记列表 + 按习惯日期记录 | ✅ |
| JSON / CSV 导入导出（含校验） | ✅ |
| 9 套主题（含 OLED 纯黑）+ 组件独立主题 | ✅ |
| 5 种小组件 + 组件内打卡 + 30 分钟刷新 | ✅ |
| 提醒（总开关 + 每习惯时间 + 免打扰） | ✅ |
| 深链 + QS Tile + 文件分享导入 | ✅ |
| 全中文界面，无英文硬编码 | ✅ |
| 状态栏 insets + 留白 | ✅ |
| release 签名，支持覆盖更新 | ✅ |

## 构建与测试

```bash
export JAVA_HOME="E:/DevTools/jdk-17"
export ANDROID_HOME="E:/DevTools/android-sdk"
export GRADLE_USER_HOME="E:/DevTools/gradle-home"
GRADLE="E:/DevTools/gradle-8.7/bin/gradle.bat"
PROJ="E:/Projects/SevenGridV2/00_Source"

# 全部单元测试（65 个）
"$GRADLE" -p "$PROJ" :app:testDebugUnitTest

# release 构建
"$GRADLE" -p "$PROJ" :app:assembleRelease
```

## 签名信息

- 当前使用 **Android 默认 debug 签名**（`~/.android/debug.keystore`），与旧包一致
- 证书 SHA-256：`3019ec609bb415807e9b32a7b29eded8abcc08c20ca5b48c3e152e2ca04fa3a1`
- `00_Source/app/keystore/` 下的旧 release 密钥库保留但不再使用
- **后续更新必须保持 `applicationId = app.sevengrid.clone` + debug 签名，否则无法覆盖安装**

## 产物

- `02_Output/app-release-v1.1.0.apk`：可覆盖安装的 v1.1.0，MD5 `f8b878c45412b8f6b44f2917f41028a4`
- `02_Output/build_release.log`：构建日志
- （历史）`app-release-v1.0.0.apk`：com.xm.habit + release 签名，与旧版共存的那版

## 待确认（PRD 附录 B）

1. 免打扰时段：已按保留实现（设置里有开关，起止相同则无效）
2. 周复盘提醒：已按不做处理（复盘页手动进入）
