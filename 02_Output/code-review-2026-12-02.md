# XM Habit 全量静态代码审查报告

**审查时间**：2026-12-02
**审查版本**：`1.16.0 beta 10`（versionCode 19）
**范围**：`app/src/main` 全部 42 个 Kotlin 文件（约 280KB）、AndroidManifest、Gradle 配置、备份规则、widget 资源
**方式**：只读静态审查，**未修改任何代码**

---

## 0. 先说两个与预期不符的事实

用户提到的两项在项目里**并不存在**，这决定了后面的审查口径：

| 预期 | 实际 | 影响 |
|---|---|---|
| Room 数据库 | **手写 `SQLiteOpenHelper`**（`data/Database.kt`） | 没有 Room 的编译期校验、自动迁移、主线程检查。所有风险由手写 SQL 承担 |
| ViewModel 层 | **没有 ViewModel**，Composable 直接调 `Repository` 同步方法 | 生命周期无宿主、状态全在 `remember` 里、数据库访问全在主线程 |

这两点不是"要改成 Room/ViewModel"的结论，而是：**现在所有数据库调用都发生在主线程，且没有任何生命周期边界**，这是下面 G1/G2/G3 的共同根源。

---

## 一、严重问题（必须改）

### S1. 导入备份后 App 会崩溃 —— SharedPreferences 值类型被覆盖

- **位置**：`data/Prefs.kt:69`（`all()`）、`data/Prefs.kt:71-75`（`applyAll()`）、`data/Repository.kt:292`
- **原因**：
  ```kotlin
  fun all(): Map<String, String> = sp.all.mapValues { it.value.toString() }   // Int/Boolean 全变 String
  fun applyAll(values: Map<String, String>) {
      values.forEach { (k, v) -> editor.putString(k, v) }                      // 全部按 String 写回
  }
  ```
  但读取时是强类型：`appAlias` 用 `getInt`、`onboardingDone`/`remindersEnabled`/`showCountOnWidget`/`focusPinEnabled` 用 `getBoolean`。
  SharedPreferences 内部是 `Map<String, Object>`，`putString` 会把已有 Integer/Boolean 覆盖成 String。之后 `getInt()` 强转 → **`ClassCastException`**。
- **触发路径**：设置 →「导入备份」→ 导入成功 → 进设置页「应用名」行读 `prefs.appAlias` → 崩溃。
- **建议**：`applyAll` 按已知 key 还原类型：
  ```kotlin
  private val INT_KEYS = setOf("appAlias")
  private val BOOL_KEYS = setOf("onboarding_done", "reminders_enabled", "widget_show_count", "focus_pin_enabled")
  // when (k) { in INT_KEYS -> putInt(...); in BOOL_KEYS -> putBoolean(...); else -> putString(...) }
  ```
  更稳的做法是导出时保留类型（`Map<String, Any>`），导入时按运行时类型分派。

---

### S2. 数据库升级会清空全部用户数据

- **位置**：`data/Database.kt:101-105`
- **原因**：
  ```kotlin
  override fun onUpgrade(db, oldVersion, newVersion) {
      listOf("habits","checks",...).forEach { db.execSQL("DROP TABLE IF EXISTS $it") }
      onCreate(db)   // 全部重建
  }
  ```
  `DB_VERSION = 1` 所以现在没触发。但**下一次任何 schema 变更（加一个字段）都会让所有用户的历史打卡清零**，且不会有任何提示。
  另外**没有 `onDowngrade`** —— 用户装回旧版本时 SQLite 会抛 `SQLiteDowngradeFailedException`，App 直接启动崩溃。
- **建议**：
  1. 改增量迁移：`if (oldVersion < 2) { db.execSQL("ALTER TABLE habits ADD COLUMN xxx ...") }`，禁止 DROP。
  2. 补 `onDowngrade`：至少 `db.version = newVersion`（宽容降级）而不是崩溃。
  3. 迁移前做一次自动导出到 `cacheDir` 作兜底。

---

### S3. 引导页点「完成」不会消失

- **位置**：`ui/MainActivity.kt:93-96`、`ui/OnboardingScreen.kt:25-28`
- **原因**：
  ```kotlin
  if (!prefs.onboardingDone) {          // prefs.onboardingDone 是普通属性，不是 Compose State
      OnboardingScreen(repo, onDone = { prefs.onboardingDone = true })
      return
  }
  ```
  `prefs.onboardingDone = true` 只写 SharedPreferences，**不触发任何重组**。`OnboardingScreen` 内部 `finish()` 也是写同一个属性。
  结果：点完成后界面停在原地，**必须杀进程重开 App** 才进得去。
- **建议**：把开关提升成状态：
  ```kotlin
  var onboarded by remember { mutableStateOf(prefs.onboardingDone) }
  if (!onboarded) { OnboardingScreen(repo, onDone = { prefs.onboardingDone = true; onboarded = true }) }
  ```

---

### S4. 通知权限从未请求，提醒功能完全无效

- **位置**：`widget/ReminderScheduler.kt:55-75`（发通知）、`AndroidManifest.xml:5`（声明权限）
- **原因**：`targetSdk = 35`，`POST_NOTIFICATIONS` 属于**运行时权限**。全项目 grep `requestPermission` / `ActivityResultContracts.RequestPermission` **零命中**。
  表现：用户在设置里打开提醒 → 闹钟正常触发 → `NotificationManager.notify()` 被系统静默丢弃 → **永远不会有通知**，且不报错。
- **建议**：设置页打开「提醒」开关时：
  ```kotlin
  val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) repo.prefs.remindersEnabled = true else /* 提示去系统设置 */
  }
  if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
  ```
  同时在设置页显示当前授权状态，未授权时置灰开关并给跳转入口。

---

### S5. 外键约束从未开启，`ON DELETE cascade` 形同虚设

- **位置**：`data/Database.kt:45, 58, 68, 81`（四处声明外键）；**全局无** `setForeignKeyConstraintsEnabled`
- **原因**：SQLite 默认 `PRAGMA foreign_keys = OFF`。`SQLiteOpenHelper` 不会自动打开。所以四张子表的级联删除**从来没生效过**。
  `deleteHabit` 靠手写 4 条 delete 兜住了（`Repository.kt:70-72`），但**导入备份、将来新增的表、任何漏写的删除路径都会留下孤儿行**。
- **建议**：`onConfigure` 里开启：
  ```kotlin
  override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
  ```
  ⚠️ **必须先改 S6，否则开了外键会立刻清空打卡数据。**

---

### S6. `saveHabit` 用 CONFLICT_REPLACE，开外键后会级联删掉全部打卡

- **位置**：`data/Repository.kt:40-43`
- **原因**：
  ```kotlin
  db.insertWithOnConflict("habits", null, h.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
  ```
  `CONFLICT_REPLACE` 的语义是 **DELETE 冲突行 + INSERT**。现在外键没开（S5）所以侥幸没事。一旦按 S5 开启，用户**编辑习惯名** → REPLACE 触发 `ON DELETE cascade` → 该习惯所有 `checks`/`notes`/`skips`/`measurements` 被删。
  这是当前代码里**最危险的定时炸弹**：两个独立的"改进"（开外键、加迁移）任一落地都会引爆。
- **建议**：改成显式 update-then-insert：
  ```kotlin
  val rows = db.update("habits", h.toValues(), "id=?", arrayOf(h.id))
  if (rows == 0) db.insert("habits", null, h.toValues())
  ```
  `checks` / `day_notes` / `day_skips` / `day_measurements` 同样问题（`Repository.kt:115, 159, 182, 211`），一并改。

---

### S7. CSV 导出/导入遇换行即损坏笔记

- **位置**：`data/ImportExport.kt:222-230`（`parseCsv`）、`217-220`（`csv`）
- **原因**：导出时 `csv()` 正确加了引号并转义内部引号，但**导入时 `parseCsv` 用 `lineSequence()` 逐行切分**，`parseLine` 只在单行内处理引号状态。
  笔记里有换行 → 导出的 CSV 出现"引号内换行" → 导入时被当成两行 → **列错位、内容串到下一个习惯、或整表解析失败**。
- **建议**：改成流式字符扫描（状态机跨行推进），或在导出时把 `\n` 转义为 `\\n` 并在导入时还原（更简单，且不破坏 CSV 兼容性）。

---

### S8. 未来日期可以打卡，污染周统计

- **位置**：`ui/HomeScreen.kt:188`（`onCheck = { date -> repo.cycleCheck(habit.id, date) }`）、`:251`（`onClick = { onCheck(date.toString()) }`）
- **原因**：格子的点击直接调 `cycleCheck`，**没有任何 `date <= today` 校验**。今天是周三时点周四~周日，会写入未来日期的 `checks` 行。`WidgetData.weekDoneDays` 立刻把它算进本周进度 → **本周"达标"虚高**，统计页热力图也会出现未来日期亮点。
- **建议**：在数据层入口拦截（比 UI 层更可靠）：
  ```kotlin
  fun cycleCheck(habitId: String, date: String) {
      if (date > LocalDate.now().toString()) return   // ISO 日期字符串可直接字典序比较
      ...
  }
  ```
  UI 层同时把未来格子置为 disabled 并降低对比度。

---

## 二、一般问题

### G1. 主线程数据库 + 主线程组件刷新，一次打卡触发 5 个组件重建

- **位置**：`data/Repository.kt:22-26`；`ui/HomeScreen.kt:83-86`；`widget/WidgetUpdater.kt:12-47`
- **原因**：
  - 所有 `repo.habits()/checks()/skips()/notes()` 都在 Composable 里同步调用（`remember(version) { repo.habits(false) }`）。
  - `changed()` 同步执行 `WidgetUpdater.update()`：遍历 5 个 provider 发广播，其中 `updateWeek` 还 `Repository(context)` + 再查一次库 + 构建 RemoteViews。
  - `cycleCheck` 在 skip 分支会触发**两次** `changed()`（`Repository.kt:123` + `:131`）。
  - 结果：一次打卡 ≈ 2 次全量查询 + 10 次组件重建 + 全部闹钟重设，**全在主线程**。
- **建议**：`changed()` 改成进程级协程 + 300ms 防抖：
  ```kotlin
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var pending: Job? = null
  fun changed() {
      _version.value++
      pending?.cancel()
      pending = scope.launch { delay(300); WidgetUpdater.update(appContext); ReminderScheduler.reschedule(appContext) }
  }
  ```

### G2. 17 处 `Repository` 实例，从不 close，Activity 重建就多一个连接

- **位置**：`ui/MainActivity.kt:72`、5 个 widget provider、`WeekWidgetService.kt:56`、`WidgetUpdater.kt:41`、`ReminderScheduler.kt:21`、`CheckInReceiver.kt:32,47` 等
- **原因**：每次 `Repository(context)` 都 `new DbHelper` + `new Prefs`。`DbHelper.close()` **全项目零调用**。旋转屏幕、切换语言（`setApplicationLocales` 会重建 Activity）、切换深色模式都会新建一个 SQLiteOpenHelper。
  `_version` 是实例字段，不同实例之间不共享 → 理论上存在"写了库但界面不刷新"的可能。
- **建议**：做成 Application 级单例（`object RepoHolder { @Volatile private var inst: Repository? = null; fun get(ctx): Repository = ... }`），全局共用一个 `_version`。

### G3. 54 处 `remember`，0 处 `rememberSaveable`

- **位置**：`ui/MainActivity.kt:98-101`（tab / editorId / editorOpen / notesOpen）、`HomeScreen.kt:76-77`（anchor / quick）、`StatsScreen.kt:111`（openedId）等
- **原因**：全部是普通 `remember`。旋转屏幕、系统回收进程、切语言重建 Activity → **tab 跳回默认、编辑器里输入的内容全部丢失、周视图跳回本周、统计详情关闭**。
  这是"往期记录/草稿丢失"最直接的来源。
- **建议**：能直接换的换 `rememberSaveable`；`LocalDate` 等类型写自定义 `Saver`。编辑器草稿优先级最高。

### G4. 打卡后重设全部闹钟

- **位置**：`data/Repository.kt:25` → `widget/ReminderScheduler.kt:20-52`
- **原因**：`reschedule()` 每次都 `Repository(context)` + `habits(false)` 查库 + 对每个习惯 `cancel` + `setInexactRepeating`。任何数据变更（打卡、改笔记、切主题）都触发。
- **建议**：只在 `remindersEnabled` / `habit.reminderTime` / 免打扰时段变更时调用，其余走轻量分支。

### G5. 导入/导出全在主线程

- **位置**：`ui/SettingsScreen.kt:427-458`（导出/导入回调）、`ui/MainActivity.kt:130-144`（文件分享导入）
- **原因**：`repo.exportData()`（全量查库）+ JSON 序列化 + 文件读写 + `repo.replaceAll()`（事务内全量写）**全部同步执行在 UI 线程**。数据量上千行时明显卡顿，几万行会 ANR。
- **建议**：界面层包 `lifecycleScope.launch { withContext(Dispatchers.IO) { ... } }`，期间显示 `isImporting` 进度与禁用按钮。

### G6. 620ms 完成反馈期间切页会丢打卡

- **位置**：`ui/TodayScreen.kt:250-258`
- **原因**：
  ```kotlin
  LaunchedEffect(confirming) {
      if (confirming) { haptic...; delay(620); onConfirm(); confirming = false; target = 0f }
  }
  ```
  `onConfirm()` 在 `delay` 之后。用户在 620ms 内切 tab 或被系统回收 → LaunchedEffect 取消 → **UI 已经演完"已完成 ✓"，数据没落库**。
- **建议**：**先落库再演反馈**（顺序反过来），或把 `onConfirm()` 放进 `withContext(NonCancellable)`。

### G7. 深链与文件导入在 Activity 已存在时失效

- **位置**：`ui/MainActivity.kt:78-79`、`:116-127`、`:130-144`；`AndroidManifest.xml:22`（`launchMode="singleTop"`）
- **原因**：`deepLink` / `fileUri` 只在 `onCreate` 里取自 `intent`，**没有实现 `onNewIntent`**。App 在前台时再点通知、小组件或分享文件进来，新 intent 被丢弃，`LaunchedEffect` 不会重跑。
- **建议**：`onNewIntent` 里把新 `intent.data` 推入 `mutableStateOf`，`setContent` 里读这个 State 而不是 `onCreate` 的局部变量。

### G8. 通知小图标用系统内置图标

- **位置**：`widget/ReminderScheduler.kt:68`
- **原因**：`setSmallIcon(android.R.drawable.ic_dialog_info)`。Android 要求小图标是**纯白剪影**，系统图标带多色/灰底，在多数 ROM 上会显示成灰方块或空白。
- **建议**：新增 `drawable/ic_notification.xml`（24dp 单色矢量，只填 `#FFFFFF`）。

### G9. `setting()` 可能返回 null 触发 NPE

- **位置**：`data/Repository.kt:248-253`
- **原因**：`c.getString(...)` 声明返回非空 `String`，但建表语句是 `value text`（可空）。一旦某行 `value IS NULL`，Kotlin 对平台类型的非空断言会抛 NPE。
- **建议**：`val v: String? = c.getString(idx); return v ?: default`。

### G10. `importCsvZip` 强制非空会抛 NPE，且异常原文直接给用户

- **位置**：`data/ImportExport.kt:154, 160, 161, 162, 168`；`ui/SettingsScreen.kt:455`
- **原因**：`s(r, "id")!!` / `s(r, "habitId")!!` 等在 CSV 缺列时直接 NPE。`BackupValidator` 只校验表名，不校验列。异常经 `catch (e: Exception)` → `importFailed.format(e.message)` → 用户看到 `null` 或英文栈信息。
- **建议**：导入前校验必需列并给出中文提示（"备份文件缺少 habitId 列"）。

### G11. 导入无大小 / zip bomb 防护

- **位置**：`data/ImportExport.kt:127-142`
- **原因**：`ZipInputStream` 逐 entry 读入内存，无累计字节上限；JSON 也无长度上限。损坏或恶意文件可直接 OOM。
- **建议**：累计解压字节超过 50MB 或 entry 数超过 20 就中止并给中文提示。

### G12. 更新检查是手写字符串扫描，易误判

- **位置**：`domain/UpdateChecker.kt:53-83`（`stringField`）、`:129-162`（`splitTopLevelObjects`）、`:95-107`
- **原因**：
  - `stringField` 只找键名的**第一次出现**。Release body 里若出现 `"browser_download_url"` 字样，会把正文当下载地址。
  - `else -> sb.append(json[i + 1])` 对 `\uXXXX` 处理错误 → 带中文的 release notes 会乱码。
- **建议**：直接换 `org.json.JSONObject`（`ImportExport` 已经在用，无新增依赖）。

### G13. 「删除全部数据」不重置偏好设置

- **位置**：`ui/SettingsScreen.kt:471-474`
- **原因**：`repo.replaceAll(BackupData())` 只清数据库，`prefs` 里的 `onboardingDone`、`remindersEnabled`、`theme` 等全部保留。用户点了"删除全部数据"后不会回到引导页，但习惯真没了 —— 语义不一致。
- **建议**：明确范围。要么连 prefs 一起 `clear()`（并把 `onboardingDone` 置 false 回到引导），要么把按钮文案改成"清空习惯与打卡记录"。

### G14. 系统备份排除数据库，换机会丢全部记录

- **位置**：`res/xml/backup_rules.xml`、`res/xml/data_extraction_rules.xml`、`AndroidManifest.xml:10`
- **原因**：`allowBackup="true"` 但两个规则文件都 `exclude domain="database" path="sevengrid.db"`。
  结果：云备份/换机迁移后，**SharedPreferences 里的设置还在，打卡记录全没**。用户完全无法预期这种半恢复状态。
- **建议**：二选一并说明——① 把 DB 纳入备份（去掉 exclude）；② `allowBackup="false"`，在设置页明确写"本应用不参与系统云备份，请手动导出备份文件"。

---

## 三、可优化项

| # | 位置 | 说明 |
|---|---|---|
| O1 | `ui/Anim.kt` 全文 | **整文件死代码**：`AppAnim`、`animateCellAlpha` 零引用，可直接删 |
| O2 | `ui/ReviewScreen.kt` 全文 | **死代码**，无人调用。连锁后果：`weekly_reviews` 表在 App 内永远为空（唯一写入方是它），而 `ui/TodayScreen.kt:83-84` 读 `repo.review(lastWeekKey)` 做 FocusPin → **永远返回 null，聚焦置顶功能从未生效** |
| O3 | `data/Repository.kt:255-259` | `setSetting()` 零调用，`settings` 表是死表（UI 全走 SharedPreferences），但备份里还在导它 |
| O4 | `data/Repository.kt:189-213` | `measurements` 只有 `HomeScreen.kt:443` 写入，**没有任何 UI 读取展示** |
| O5 | `app/build.gradle.kts:47` | `isMinifyEnabled = false` → release 不混淆不裁剪不做资源压缩。12MB 的包有可观压缩空间（R8 + `shrinkResources`） |
| O6 | `app/build.gradle.kts:31-38` | `signingConfigs.release` 定义了却用 debug 签名 → 死配置，且 `storeFile` 在**配置阶段**求值（keystore.properties 缺失时路径为 `app/null`） |
| O7 | `app/build.gradle.kts:74` | `material-icons-extended` 只为 4 个图标引入，整个库数百 KB~数 MB。可换 `material-icons-core` 或自绘 4 个 vector |
| O8 | 全局：201 个 `Text`，仅 7 处 `maxLines` | 系统字体放大到 1.3x 时，列表行、统计卡数字、设置项值极易溢出/撑高。重点补 `maxLines` + `overflow = Ellipsis` |
| O9 | `ui/Theme.kt:3` | `isSystemInDarkTheme` 导入未使用 |
| O10 | `ui/MainActivity.kt:21, 57` | `Arrangement`、`Color` 导入未使用（各 0 次引用） |
| O11 | `ui/MainActivity.kt:198-203` | `items` 每次重组都重建 `listOf(...)`，可 `remember` |
| O12 | `data/Repository.kt:76-82` | `reorderHabits` 逐个 update 无事务，中途失败会留下部分排序 |
| O13 | `data/Repository.kt:86-96` | `checks()` 无 `limit`，习惯多 + 年数长时全量加载进内存 |
| O14 | `domain/UpdateChecker.kt:41-43` | `major*10000 + minor*100 + patch`：patch ≥ 100 会进位到 minor，版本比较出错 |
| O15 | `app/build.gradle.kts:65-76` | compose-bom `2024.09.03`、core-ktx `1.13.1` 偏旧（compileSdk 35 时代），建议升到 2025 稳定版 |
| O16 | `AndroidManifest.xml:16` | `supportsRtl="false"` —— 明确放弃 RTL 布局，将来要支持阿拉伯语/希伯来语需改 |
| O17 | `ui/OnboardingScreen.kt:33` | `Column(fillMaxWidth().padding(24.dp))` **没有背景色也没有状态栏 padding**，内容会贴到状态栏下 |
| O18 | `ui/HomeScreen.kt:83-86` | 用 `remember(version)` 缓存查询结果，`version` 每次 `changed()` 都变 → 等价于"任何变更都全量重查"，缓存意义有限 |
| O19 | `widget/WidgetKit.kt:442-446` | `habitTint()` 名字暗示"按 skin 调色"，实际只是 `Color.parseColor(hex)` 加兜底，命名有误导 |
| O20 | `ui/MainActivity.kt:152-165` | `Scaffold` 的 bottomBar 始终显示，编辑器/笔记页是叠加在 Scaffold 之外的 `if` 块，若编辑器自身无全屏背景会透出底部导航 |

---

## 四、数据流完整性专项核对

用户特别关注「打卡 / 补签 / 往期记录是否保存完整」，逐条核对结果：

| 环节 | 现状 | 结论 |
|---|---|---|
| 本周格子打卡 | `HomeScreen.kt:188` → `cycleCheck` → `setCheck` | ✅ 落库正确，但**无未来日期保护**（S8） |
| 今日页滑块打卡 | `TodayScreen.kt:133` → 620ms 后 `cycleCheck` | ⚠️ 反馈期间取消会丢（G6） |
| 小组件打卡 | `CheckInReceiver.kt:32` → `cycleCheck` → `WidgetUpdater` | ✅ 路径完整 |
| 补签（长按面板） | `HomeScreen.kt:432-445` → `setCheck` / `setSkip` | ✅ 路径完整 |
| 往期周浏览 | `HomeScreen.kt:76` 的 `anchor` + `repo.checks(from, to)` | ⚠️ 旋转后跳回本周（G3） |
| 笔记 | `saveNote` / `note()` | ✅ 落库完整，**但 CSV 往返会因换行损坏**（S7） |
| 跳过（休息日） | `setSkip` / `isSkipped` | ✅ 完整 |
| 周复盘 | `ReviewScreen` 不可达 → `saveReview` 零有效调用 | ❌ **App 内无法产生数据**，只能靠导入（O2） |
| FocusPin（聚焦置顶） | 读 `repo.review(...)`，恒为 null | ❌ **功能从未生效**（O2） |
| 测量值 | 有写入，无读取 UI | ⚠️ 半死功能（O4） |
| 备份往返 | JSON 往返一致；CSV 往返有损；prefs 类型被破坏 | ❌ **S1 + S7 导致往返不安全** |

---

## 五、离线与权限核对

| 项 | 结论 |
|---|---|
| 联网点 | 只有一处：`util/UpdateDownloader.kt:33` 访问 `api.github.com/repos/xm0710/XM-Habit/releases` 检查更新，用户主动点击才触发。**其余全部本地**，SQLite + SharedPreferences，无任何后台上报、无第三方 SDK、无统计埋点 |
| `INTERNET` | 必要（在线更新） |
| `POST_NOTIFICATIONS` | 声明了但**从未运行时请求** → 提醒功能失效（S4） |
| `RECEIVE_BOOT_COMPLETED` | 必要（开机重设闹钟 + 刷新组件） |
| `VIBRATE` | 必要（滑块打卡触感） |
| 缺失权限 | 无。使用 `setInexactRepeating` 而非 `setExact*`，因此**不需要** `SCHEDULE_EXACT_ALARM`（这是正确取舍） |

**离线能力结论**：完全可离线使用，断网时唯一受影响的是"检查更新"。

---

## 六、权限 / 备份 / 导出 / 组件刷新专项

| 项 | 现状 |
|---|---|
| 导出权限 | 使用 SAF（`CreateDocument`），无需存储权限 ✅ |
| 导入权限 | 使用 SAF（`OpenDocument`）+ `content://` intent-filter，无需存储权限 ✅ |
| FileProvider | 已声明，`authorities` 用 `${applicationId}` ✅ |
| `content://` intent-filter 攻击面 | `MainActivity` 暴露 `application/json`/`zip`/`csv`，**任何应用都能发**，一发就执行 `replaceAll`（清库重写）。建议加一次确认弹窗（"是否导入来自 X 的备份？"）再执行 |
| 系统备份 | 排除 DB（G14） |
| 组件刷新 | 打卡后走 `partiallyUpdateAppWidget` + `notifyAppWidgetViewDataChanged`，滚动位置保住 ✅；但每次都全量重建 5 个组件（G1） |
| 组件尺寸自适应 | beta 10 已补齐 `minResize*` + 108dp 以下隐藏表头 ✅ |

---

## 七、修改顺序（按优先级）

### 第一梯队 —— 数据安全，必须最先做

1. **S6** 把 `saveHabit/setCheck/saveNote/setSkip/saveMeasurement` 的 `CONFLICT_REPLACE` 改成 update-then-insert
2. **S5** 开启 `setForeignKeyConstraintsEnabled(true)`（必须在 S6 之后）
3. **S1** 修 `Prefs.applyAll` 的类型覆盖（否则用户一导入备份就崩）
4. **S2** 写增量迁移 + `onDowngrade`（防下次改表清空历史）
5. **S7** 修 CSV 换行损坏

### 第二梯队 —— 功能失效，用户能直接感知

6. **S3** 引导页不消失
7. **S4** 请求通知权限（否则提醒永远不响）
8. **S8** 未来日期禁止打卡
9. **G6** 620ms 反馈期间丢打卡
10. **G7** `onNewIntent` 补深链

### 第三梯队 —— 性能与稳定性

11. **G2 + G1** Repository 单例 + `changed()` 协程化 + 300ms 防抖
12. **G5** 导入导出挪到 `Dispatchers.IO`
13. **G4** 闹钟只在相关变更时重设
14. **G3** `rememberSaveable`（编辑器草稿优先）

### 第四梯队 —— 清理与观感

15. **O1~O4** 删死代码（`Anim.kt`、`ReviewScreen.kt`、`setSetting`），或反过来把「周复盘」真正接通（现有 FocusPin 依赖它）
16. **G12** 换 `org.json`
17. **G8** 补通知小图标
18. **G14** 明确备份策略 + 设置页文案
19. **G13** 明确"删除全部数据"范围
20. **O5~O7** 开 R8、清死配置、收图标库 → 包体积
21. **O8** 补 `maxLines`，做一次大字体走查

---

## 八、审查方法说明与边界

- 本报告基于**静态阅读**，未编译、未运行、未在设备上验证。
- 无模拟器/真机，因此以下结论属于"代码层面确定、运行时表现需实测"：
  - S1 的崩溃路径（需实际导入一次备份）
  - S4 的通知被拦截（需在 Android 13+ 上看通知权限状态）
  - G1 的主线程耗时（需看实际数据量）
- 行号对应审查时的 `1.16.0 beta 10` 源码状态；后续改动可能偏移。
