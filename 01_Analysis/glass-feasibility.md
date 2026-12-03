# 「镂空玻璃」小组件背景可行性分析

目标定义来源：用户提供（豆包输出）。本分析基于当前源码事实（v1.16.0 beta 15, versionCode 29）。

## 结论先行

| 层级 | 可行性 | 说明 |
|---|---|---|
| 壁纸层（降采样→裁剪→预模糊） | ✅ 原生可做 | 真实像素操作，App 侧一次性烘焙 |
| 玻璃材质层（蒙层/噪点/白边/高光） | ✅ 原生可做 | 现有 XML 材质层保留，参数按豆包定义微调 |
| 折射层（SDF 边缘位移） | ✅ 原生可做（静态烘焙） | 真实位移采样，但只作用于烘焙时刻 |
| 色散层（边缘 RGB 分离） | ✅ 原生可做（静态烘焙） | 同上，幅度小、视觉增益边际 |
| 滚动同步（壁纸随桌面横移） | ❌ 原生不可做 | 拿不到页码/偏移信号；豆包的「定时近似」「页面对应」两个降级**同时失效**（触发信号不存在） |
| 真正动态玻璃 | ❌ 系统级 | 需自定义 Launcher / 系统桌面源码 / LSPosed（澎湃柔光玻璃即私有实现） |

**推荐路线：静态近似（方案 A）+ 两个智能重烘焙钩子**。观感可达目标定义的 85~90%，耗电为零。

## 九问逐答（结合源码）

1. **小组件类型**：原生 `AppWidget` + `RemoteViews`（非 Glance、非自定义 View）。5 个 Provider（Week/Today/Habit/Heatmap/Clock，见 `widget/` 目录），全部走 `WidgetKit.shell()` 统一外壳。
2. **背景绘制方式**：XML layer-list drawable + `ImageView`。`widget_week.xml` 等五个布局都是三层叠：`card_bg`（染色层）→ `card_frosted`（磨砂专用，**不染色**独立 ImageView，物理隔离 colorFilter 残留）→ `card_stroke`。改壁纸玻璃只动 `card_frosted` 的 src，结构顺。
3. **能否读壁纸位图**：**能**。`WallpaperManager.getWallpaper(FLAG_SYSTEM)`（API 24+，minSdk 24 满足）、`getWallpaperId()` 可检测壁纸更换。
4. **能否获取桌面页数和横向滚动偏移**：**不能**。第三方应用无任何公开 API 从系统桌面（Launcher3/澎湃/Nova）获取滚动位置；RemoteViews 也没有逐帧更新机制（updatePeriodMs 下限 30 分钟）。
5. **能否同步更新裁剪位置**：**不能实时**。唯一的合法触发点是 `onAppWidgetOptionsChanged`（尺寸变化，5 个 Provider 已实现）和自检/数据更新路径——都不是滑动事件。定时轮询没有意义：没有偏移信号可对齐，乱切反而假。
6. **三样渲染在哪层实现**：全部在 **App 侧烘焙管线**（新文件 `widget/GlassBackdrop.kt`，IO 线程一次性执行）：降采样 → 居中裁剪 → StackBlur（自实现 ~40 行，不引依赖）→ 16% 蒙版 → SDF 边缘位移采样 → RGB 边缘分离 → 圆角 alpha mask → 缓存 filesDir。都是**真实像素操作**，只是静态。
7. **原生 AppWidget 能实现到什么程度**：静态玻璃窗口 ≈ 目标观感的 90%。材质五要素（蒙层 16%、噪点 3-6%、白边、高光、折射色散）全部真实；缺的只有「跟随」。
8. **最接近的降级**：静态居中裁剪 + **尺寸变化重烘焙**（resize 时按新宽高比重新裁剪，保持「窗口感」）+ **壁纸 id 变化重烘焙**。豆包列的「定时近似」「页面对应」在本项目等于不可用。
9. **哪些必须系统级**：实时动态玻璃。LSPosed 模块 hook 桌面 / 自带 Launcher 的 blur 容器 / 动态壁纸方案都不属于本 App 野路。

## 文件级实现结构（方案 A）

```
widget/GlassBackdrop.kt          [新] 烘焙管线（见上图）
  - bake(context, widthDp, heightDp): File
  - 缓存: filesDir/glass/<wallpaperId>_<w>_<h>.png
  - 触发: shell() 内壁纸 id 比对；providers 的 onAppWidgetOptionsChanged
widget/WidgetKit.kt              [改] shell() frosted 分支:
  - card_frosted: setImageViewUri(烘焙 PNG 的 FileProvider uri)
    （绕开 RemoteViews 1MB Binder 事务上限；备选 setImageViewBitmap + 控制在 ~500×280px）
res/layout/widget_week|today|habit|heatmap|clock.xml  [改]
  - card_frosted 之上新增 card_frost_material ImageView
    src = widget_card_frost_material.xml（噪点 + 顶高光 + 白边，不染色）
res/drawable/widget_card_frost_material.xml      [新]
  - 噪点层（现有 widget_noise.png，浓度按 3~6% 校准）
  - 顶部高光 0.5~1px + 白边 0.8~1.5px @ 40~70%
res/values/strings.xml / WidgetSkin / 设置页      [改]
  - 新增第四种背景模式 "glass"（保留 solid/blur/frosted，避免再次全盘推翻）
```

**必须绕的坑**：`WidgetKit` 头注释写明「不传位图」（Binder 1MB 事务上限）。壁纸玻璃是本项目唯一合法例外——走 `setImageViewUri` + FileProvider（桌面进程自己加载文件，不占事务）；烘焙分辨率控制在 ~500×280（模糊内容放大不失真），内存与视觉兼顾。烘焙失败（无壁纸权限异常等）降级回现有 frosted drawable，不会白屏。

## 参数真实性标注（豆包定义 vs 实现方式）

| 参数 | 实现 | 真实度 |
|---|---|---|
| 预模糊 1.5~3px | StackBlur 作用于降采样位图 | 真实（降采样等效放大模糊强度，半径需按目标分辨率折算） |
| 蒙层 12%~20% 白 | 位图像素混合 | 真实 |
| 内部模糊 0.4~1.2px | 并入预模糊半径 | 真实（烘焙时刻） |
| 噪点 3%~6% | drawable 噪点层透明度 | 真实（图层叠加） |
| 白边 0.8~1.5px @40~70% | drawable stroke | 真实 |
| 高光 0.5~1px | drawable 渐变 | 真实 |
| SDF 折射 边缘 1~2.2px | 位移采样烘焙 | 真实（静态） |
| RGB 色散 0.4~0.8px | 边缘通道分离烘焙 | 真实（静态） |
| 壁纸跟随桌面横移 | — | **模拟不了**，任何"轻微跟随"都是假的 |
| 左上/顶部高光方向 | drawable | 真实 |

## 实施顺序（按豆包优先级，落地版）

1. GlassBackdrop：壁纸读取 + 降采样 + 裁剪 + StackBlur（先不折射）
2. 布局加材质层，参数按豆包数值校准（蒙层 16% / 噪点 4% / 白边 1.2px@55%）
3. 折射 + 色散烘焙（做成常量开关，效果不明显就关）
4. 重烘焙钩子：壁纸 id 比对 + resize
5. 装机验收，决定是否保留旧 frosted 模式

## 风险与边界

- **HyperOS 壁纸权限**：读壁纸一般无需特殊权限，但个别 ROM 对 `getWallpaper` 有限制——降级路径必须存在
- **耗电**：烘焙只发生在换壁纸/改尺寸/首次设置，运行时零开销
- **视觉预期**：SDF 折射与 RGB 色散在 ~500px 烘焙图上每像素位移 <2px，效果极其含蓄；豆包定义「边缘明显」更多靠白边和高光撑，折射色散属于锦上添花
- **不能承诺的**：任何「滑动时组件内壁纸跟着动」的效果，安装包层面无解
