# 更新系统重写大纲（v1.21.x 方向）

> 依据用户 2026-12-03 规格整理。目标：主动选源、状态机清晰、OEM 全兼容（小米 ✓ / VIVO ✓）。

## 一、现状 vs 新规格

| 维度 | 现状（v1.20.0） | 新规格 |
|---|---|---|
| 下载源 | 自动：直链失败/停滞→自动切镜像；失败弹窗给「换镜像/浏览器/选包」三出路 | **用户主动三选一**：GitHub 直链 / Mirror 镜像 / 浏览器拉取，切换只影响下一次下载 |
| 触发 | 检查更新→弹窗→下载→**自动弹安装确认框** | 检查更新→按所选源执行；下载完成只进「待安装」，**装不装由用户再触发** |
| 本地包复用 | 只在下载时查（HEAD 比大小） | 检查更新时**先查本地完整包**，校验通过直接进「待安装」，不重复下载 |
| 校验 | 只比大小 | **大小 + SHA-256 hash**，不过判失效、不拉安装器 |
| 安装 | PackageInstaller Session API | **FileProvider + 系统包安装器**（ACTION_VIEW，OEM 兼容性最好） |
| 状态 | Idle/Progress/Done/Failed（仅内存） | 无包 → 下载中 → 待安装 → 已安装/失效（**持久化**，重启不丢） |
| 失败提示 | 弹窗（自动弹窗+面板两处） | 轻提示 Toast「下载失败，请检查网络或下载源」，状态回退，保留重试入口 |
| App 确认框 | 权限解释弹窗 + 安装提示弹窗 | **全部去掉**，系统安装弹窗负责强确认 |

## 二、状态机（唯一，持久化在 Prefs）

```
无包(IDLE) ──下载──▶ 下载中(PROGRESS) ──完成且校验通过──▶ 待安装(READY)
   ▲                    │取消(删半成品)                        │
   │                    └失败/停滞(状态回退+Toast)             │
   │                                                        │
   └────────── 已安装(下次检查时 localCode ≥ remoteCode) ◀───┘
                        │
                        └ 校验不过/文件被清 → 失效(INVALID)，不拉安装器
```

- 持久化字段（Prefs）：`pendingTag / pendingSha / pendingSize / pendingPath`
- App 启动 + 每次进入更新管理时复核一次：文件在不在、大小对不对、hash 对不对 → 判定 待安装 / 失效 / 无包
- 「待安装」动作：复制到 cache → FileProvider `content://` → `ACTION_VIEW`（MIME `application/vnd.android.package-archive` + FLAG_GRANT_READ）→ 系统安装确认弹窗。**App 不再有自己的确认框**
- 缺「安装未知应用」授权时：仅跳授权页（系统流程），回来重试即可，不做解释弹窗

## 三、三个下载源

### 1. GitHub 直链 / Mirror（应用内下载）
- 下载地址：`release.apkUrl`；Mirror = `https://gh-proxy.com/` + 直链
- 下载到 `filesDir/update/xmhabit-<tag>.apk`（应用私有目录），进度条在更新管理面板，右侧关闭按钮**只取消下载，不删已完成的包**（半成品照旧删）
- 开始时 Toast「已开始下载 App 更新包」；完成校验通过 → 「更新包已就绪」；失败 → 「下载失败，请检查网络或下载源」+ 回退
- 下载中切换源：**不生效也不打断**（提示先取消）；失败重试用当前选中源
- 停滞检测保留（readTimeout 12s），但**不再自动换源**——源是用户选的，失败回退让用户自己选别的

### 2. 浏览器拉取
- `ACTION_VIEW(直链)` 交给系统浏览器，App 不接管进度不监听完成
- Toast「已跳转浏览器下载」
- 下载完成后两条路装回：① 检查更新时扫不到（Android 13+ 读不了 Downloads），所以提供「从下载目录选安装包」SAF 入口保留；② 用户也可以直接在浏览器/下载管理里点装
- SAF 选中的包同样走「校验 → 待安装」链路，不直接装

## 四、校验方案（大小 + SHA-256）

| 环节 | 来源 | 说明 |
|---|---|---|
| 大小 | 下载时 Content-Length 落库 `pendingSize` | 复核时文件 length 对比，秒级 |
| SHA-256 | **release-apk.yml 发布时自动计算并追加到 Release 正文**（`SHA-256: xxx` 一行）；UpdateChecker 从 body 解析 | 本地下载完算 hash 比对；历史版本没有 hash 行则降级为只验大小（标注「未校验」） |
| 校验时机 | 下载完成时 ①次；每次复核（启动/进面板）快速只验大小 + 可选 hash | 逐像素读 12MB 约 1s，放 IO 线程 |

**工作流改动**：release-apk.yml 发布步骤加 `sha256sum` 并拼进 notes。首次生效，旧 Release 无此行自动降级。

## 五、小部件「又不能用」排查（待确认症状）

三个嫌疑点，按可能性排序：

1. **ClipImageView 自定义 View（最可疑，直指 VIVO）**
   v1.20.0 把 5 个布局的磨砂层换成了自定义类 `com.xm.habit.widget.ClipImageView`（带 @RemoteView 注解）。原生/小米桌面认注解，但 **VIVO i 桌面对 RemoteViews 自定义类历史上支持不佳**——反射创建失败会抛 InflateException，整个组件「载入出现问题」。
   **彻底方案**：完全去掉自定义 View。磨砂纹理改走「烘焙位图」管线（与玻璃模式同架构：纹理+蒙版+噪点+圆角 alpha 全烘进一张图，`setImageViewBitmap` 下发，像素封顶照抄 GlassBackdrop 的 150k）。同时根治布料溢出，还不依赖任何 OEM 特性。
2. **GlassBackdrop 主线程重活**：onUpdate 在桌面进程的主线程回调里做「读壁纸+逐像素+PNG 压缩」，低端机可能卡到 ANR，桌面判组件加载失败。
   **方案**：onUpdate 先发磨砂降级版立即渲染，烘焙放 IO 线程完成后二次 `updateAppWidget` 换玻璃位图。
3. **点点尺寸 setViewLayoutWidth（API 31+）**：已有 runCatching 兜底，低版本静默忽略，不会崩——基本排除，但 VIVO 上如果 API ≥31 走新路径，需真机验证。

## 六、改动清单（预估）

| 文件 | 改动 |
|---|---|
| `util/UpdateDownloader.kt` | 重写：删自动换源/自动弹装/通知分流；加源参数、校验、状态持久化 |
| `domain/UpdateChecker.kt` | body 解析 SHA-256 |
| `data/Prefs.kt` | 新增：下载源、pendingTag/Sha/Size/Path（备份还原记得补类型键） |
| `ui/SettingsScreen.kt` | 更新管理：源三选一、状态机视图（无包/下载中+进度+关闭/待安装/失效）、Toast 全量替换弹窗 |
| `ui/MainActivity.kt` | 删自动更新弹窗的下载分支（保留检查+提示），删 readyPrompt 流程 |
| `res/xml/` + Manifest | 新增 FileProvider |
| `.github/workflows/release-apk.yml` | 发布时追加 SHA-256 到正文 |
| `widget/` | 去掉 ClipImageView（磨砂烘焙化）；玻璃烘焙挪后台线程 |
| 测试守卫 | 状态机、源选择、FileProvider、无自定义 View 断言更新 |

## 七、开放问题

1. 小部件「不能用」的具体现象与设备（见第五节，需用户确认）
2. 下载完成提示只用 Toast 的话，**后台下完是看不到的**——是否保留一条轻量通知做兜底？（现状有，规格没提）
3. 「首页显示进度条」确认：是指更新管理面板内的进度条，还是主页（今日页）也要挂一条？
