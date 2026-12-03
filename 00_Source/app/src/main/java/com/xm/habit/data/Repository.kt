package com.xm.habit.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.xm.habit.widget.ReminderScheduler
import com.xm.habit.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/**
 * 进程级单例。
 *
 * 原来 17 处 `Repository(context)` 各自 new 一个 DbHelper，从不 close；
 * 而且 `_version` 是实例字段，写入方和订阅方可能不是同一个实例，界面会莫名不刷新。
 */
object RepoHolder {
    @Volatile
    private var instance: Repository? = null

    fun get(context: Context): Repository = instance ?: synchronized(this) {
        instance ?: Repository(context.applicationContext).also { instance = it }
    }
}

class Repository internal constructor(context: Context) {
    private val appContext = context.applicationContext
    private val helper = DbHelper(appContext)
    private val db get() = helper.writableDatabase
    val prefs = Prefs(appContext)

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    // 组件刷新是 I/O + 跨进程 Binder，一次打卡原来会同步重建 5 个组件、
    // 还顺带把所有闹钟 cancel/set 一遍，全压在 UI 线程。
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Job? = null

    fun changed() {
        _version.value++
        pending?.cancel()
        pending = scope.launch {
            // 防抖：连续操作（勾选 + 打卡 + 笔记）只刷新一次
            delay(300)
            WidgetUpdater.update(appContext)
        }
        // 闹钟不在这里重设 —— 只在提醒设置或 habit.reminderTime 真变了才重设，见 saveHabit / 设置页
    }

    // ---------- habits ----------

    fun habits(includeArchived: Boolean = true): List<Habit> {
        val where = if (includeArchived) null else "archived_at IS NULL"
        return db.query("habits", null, where, null, null, null, "sort_order, created_at").use { c ->
            c.map { it.toHabit() }
        }
    }

    fun habit(id: String): Habit? = db.query("habits", null, "id=?", arrayOf(id), null, null, null)
        .use { c -> if (c.moveToFirst()) c.toHabit() else null }

    /**
     * 保存习惯。
     *
     * ⚠️ 绝不能用 CONFLICT_REPLACE：它的语义是 DELETE + INSERT，
     * 开了外键后会级联删光这个习惯的所有打卡/笔记/跳过记录。
     * 一律先 update，受影响行数为 0 才 insert。
     */
    fun saveHabit(h: Habit) {
        val old = habit(h.id)
        val values = h.toValues()
        if (db.update("habits", values, "id=?", arrayOf(h.id)) == 0) {
            db.insert("habits", null, values)
        }
        // 闹钟只在提醒时间真变了才重设。原来任何 changed()（打卡、改笔记、切主题）
        // 都会 cancel+set 全部闹钟，纯属浪费。
        if (old?.reminderTime != h.reminderTime) ReminderScheduler.reschedule(appContext)
        changed()
    }

    fun createHabit(name: String, color: String): Habit {
        val now = System.currentTimeMillis()
        val h = Habit(
            id = UUID.randomUUID().toString(),
            name = name,
            color = color,
            sortOrder = (habits().maxOfOrNull { it.sortOrder } ?: 0) + 1,
            createdAt = now,
            updatedAt = now
        )
        saveHabit(h)
        return h
    }

    fun archiveHabit(id: String, archived: Boolean) {
        val values = ContentValues().apply {
            put("archived_at", if (archived) System.currentTimeMillis() else null)
            put("updated_at", System.currentTimeMillis())
        }
        db.update("habits", values, "id=?", arrayOf(id))
        // 归档会改变活跃习惯列表，闹钟必须跟着重排
        ReminderScheduler.reschedule(appContext)
        changed()
    }

    fun deleteHabit(id: String) {
        db.delete("habits", "id=?", arrayOf(id))
        listOf("checks", "day_notes", "day_skips", "day_measurements").forEach {
            db.delete(it, "habit_id=?", arrayOf(id))
        }
        // 被删习惯的闹钟还挂在系统里，不改会照常推送一条已不存在的习惯
        ReminderScheduler.reschedule(appContext)
        changed()
    }

    /**
     * 按传入顺序重写 sort_order（长按拖动排序落库）。
     *
     * 包一个事务：这样只 fsync 一次，而不是 N 次。拖动排序是从手势回调里同步
     * 调进来的（主线程），N 条独立 update 会让松手那一下明显一顿。
     */
    fun reorderHabits(ids: List<String>) {
        db.beginTransaction()
        try {
            ids.forEachIndexed { index, id ->
                val values = ContentValues().apply { put("sort_order", index) }
                db.update("habits", values, "id=?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        changed()
    }

    // ---------- checks ----------

    fun checks(habitId: String? = null, from: String? = null, to: String? = null): List<Check> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (habitId != null) { clauses += "habit_id=?"; args += habitId }
        if (from != null) { clauses += "date>=?"; args += from }
        if (to != null) { clauses += "date<=?"; args += to }
        val where = if (clauses.isEmpty()) null else clauses.joinToString(" AND ")
        return db.query("checks", null, where, args.toTypedArray(), null, null, "date").use { c ->
            c.map { it.toCheck() }
        }
    }

    fun check(habitId: String, date: String): Check? =
        db.query("checks", null, "habit_id=? AND date=?", arrayOf(habitId, date), null, null, null)
            .use { c -> if (c.moveToFirst()) c.toCheck() else null }

    fun setCheck(habitId: String, date: String, count: Int) {
        // 长按面板会绕过 cycleCheck 直接调这里，未来日期必须在数据层统一拦住
        if (date > LocalDate.now().toString()) return
        if (count <= 0) {
            db.delete("checks", "habit_id=? AND date=?", arrayOf(habitId, date))
        } else {
            val now = System.currentTimeMillis()
            // 只更新可变字段，保留原来的 id 与 created_at（首次打卡时间不能被改写）
            val patch = ContentValues().apply {
                put("count", count)
                put("updated_at", now)
            }
            val where = "habit_id=? AND date=?"
            val args = arrayOf(habitId, date)
            if (db.update("checks", patch, where, args) == 0) {
                db.insert("checks", null, ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("habit_id", habitId)
                    put("date", date)
                    put("count", count)
                    put("created_at", now)
                    put("updated_at", now)
                })
            }
        }
        changed()
    }

    /** 打卡：点击逐次累加到每日目标封顶，再点归零（统一走领域逻辑）。 */
    fun cycleCheck(habitId: String, date: String) {
        // 未来日期不允许打卡：否则周目标会虚高，热力图也会出现未来亮点。
        // ISO 日期 yyyy-MM-dd 可以直接字典序比较。
        if (date > LocalDate.now().toString()) return
        val h = habit(habitId) ?: return
        if (isSkipped(habitId, date)) setSkip(habitId, date, false)
        val current = check(habitId, date)?.count ?: 0
        val next = com.xm.habit.domain.CheckLogic.nextCount(
            current = current,
            dailyTarget = h.dailyTarget,
            goalDirection = h.goalDirection,
            allowOvershoot = h.allowOvershoot
        )
        setCheck(habitId, date, next)
    }

    // ---------- notes / skips / measurements ----------

    fun notes(habitId: String? = null): List<DayNote> {
        val where = if (habitId == null) null else "habit_id=?"
        val args = if (habitId == null) null else arrayOf(habitId)
        return db.query("day_notes", null, where, args, null, null, "date DESC").use { c -> c.map { it.toNote() } }
    }

    fun note(habitId: String, date: String): String? =
        db.query("day_notes", null, "habit_id=? AND date=?", arrayOf(habitId, date), null, null, null)
            .use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow("note")) else null }

    fun saveNote(habitId: String, date: String, text: String) {
        if (text.isBlank()) {
            db.delete("day_notes", "habit_id=? AND date=?", arrayOf(habitId, date))
        } else {
            val now = System.currentTimeMillis()
            val where = "habit_id=? AND date=?"
            val args = arrayOf(habitId, date)
            val patch = ContentValues().apply {
                put("note", text.trim())
                put("updated_at", now)
            }
            if (db.update("day_notes", patch, where, args) == 0) {
                db.insert("day_notes", null, ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("habit_id", habitId)
                    put("date", date)
                    put("note", text.trim())
                    put("created_at", now)
                    put("updated_at", now)
                })
            }
        }
        changed()
    }

    fun skips(habitId: String? = null): List<DaySkip> {
        val where = if (habitId == null) null else "habit_id=?"
        val args = if (habitId == null) null else arrayOf(habitId)
        return db.query("day_skips", null, where, args, null, null, "date").use { c -> c.map { it.toSkip() } }
    }

    fun isSkipped(habitId: String, date: String): Boolean =
        db.query("day_skips", null, "habit_id=? AND date=?", arrayOf(habitId, date), null, null, null)
            .use { it.count > 0 && it.moveToFirst() }

    fun setSkip(habitId: String, date: String, skipped: Boolean) {
        if (date > LocalDate.now().toString()) return
        if (skipped) {
            // 重复设置休息日不应重置 created_at，也不该走 REPLACE
            if (!isSkipped(habitId, date)) {
                db.insert("day_skips", null, ContentValues().apply {
                    put("id", UUID.randomUUID().toString())
                    put("habit_id", habitId)
                    put("date", date)
                    put("created_at", System.currentTimeMillis())
                })
            }
        } else {
            db.delete("day_skips", "habit_id=? AND date=?", arrayOf(habitId, date))
        }
        changed()
    }

    fun measurements(habitId: String? = null): List<DayMeasurement> {
        val where = if (habitId == null) null else "habit_id=?"
        val args = if (habitId == null) null else arrayOf(habitId)
        return db.query("day_measurements", null, where, args, null, null, "date DESC").use { c ->
            c.map { it.toMeasurement() }
        }
    }

    fun measurement(habitId: String, date: String): DayMeasurement? =
        db.query("day_measurements", null, "habit_id=? AND date=?", arrayOf(habitId, date), null, null, null)
            .use { c -> if (c.moveToFirst()) c.toMeasurement() else null }

    fun saveMeasurement(m: DayMeasurement) {
        val where = "habit_id=? AND date=?"
        val args = arrayOf(m.habitId, m.date)
        val patch = ContentValues().apply {
            put("value", m.value)
            put("duration_seconds", m.durationSeconds)
            put("updated_at", System.currentTimeMillis())
        }
        if (db.update("day_measurements", patch, where, args) == 0) {
            db.insert("day_measurements", null, ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("habit_id", m.habitId)
                put("date", m.date)
                put("value", m.value)
                put("duration_seconds", m.durationSeconds)
                put("created_at", m.createdAt)
                put("updated_at", System.currentTimeMillis())
            })
        }
        changed()
    }

    // ---------- weekly reviews ----------

    fun reviews(): List<WeeklyReview> =
        db.query("weekly_reviews", null, null, null, null, null, "week_start_date DESC").use { c ->
            c.map { it.toReview() }
        }

    fun review(weekStart: String): WeeklyReview? =
        db.query("weekly_reviews", null, "week_start_date=?", arrayOf(weekStart), null, null, null)
            .use { c -> if (c.moveToFirst()) c.toReview() else null }

    fun saveReview(r: WeeklyReview) {
        val values = ContentValues().apply {
            put("id", r.id)
            put("week_start_date", r.weekStartDate)
            put("went_well", r.wentWell)
            put("didnt_work", r.didntWork)
            put("next_week_focus", r.nextWeekFocus)
            put("mood", r.mood)
            put("created_at", r.createdAt)
            put("updated_at", System.currentTimeMillis())
        }
        if (db.update("weekly_reviews", values, "id=?", arrayOf(r.id)) == 0) {
            db.insert("weekly_reviews", null, values)
        }
        changed()
    }

    fun deleteReview(id: String) {
        db.delete("weekly_reviews", "id=?", arrayOf(id))
        changed()
    }

    // ---------- settings & backup ----------

    fun setting(key: String, default: String = ""): String {
        db.query("settings", null, "key=?", arrayOf(key), null, null, null).use { c ->
            if (c.moveToFirst()) {
                val v: String? = c.getString(c.getColumnIndexOrThrow("value"))
                if (v != null) return v
            }
        }
        return default
    }

    fun setSetting(key: String, value: String) {
        val values = ContentValues().apply { put("key", key); put("value", value) }
        if (db.update("settings", values, "key=?", arrayOf(key)) == 0) {
            db.insert("settings", null, values)
        }
        changed()
    }

    fun exportData(): BackupData = BackupData(
        exportedAt = java.time.Instant.now().toString(),
        habits = habits(),
        checks = checks(),
        notes = notes(),
        skips = skips(),
        measurements = measurements(),
        reviews = reviews(),
        settings = prefs.all()
    )

    fun replaceAll(data: BackupData) {
        // 开着外键后，引用不存在习惯的子表行会让 insert 抛 SQLiteConstraintException，
        // 整笔回滚还把英文异常甩给用户。导入前先给出可读的中文提示。
        val ids = data.habits.map { it.id }.toSet()
        fun checkRef(kind: String, habitId: String) {
            require(habitId in ids) { "备份中的${kind}引用了不存在的习惯（${habitId}）" }
        }
        data.checks.forEach { checkRef("打卡记录", it.habitId) }
        data.notes.forEach { checkRef("笔记", it.habitId) }
        data.skips.forEach { checkRef("休息日", it.habitId) }
        data.measurements.forEach { checkRef("测量记录", it.habitId) }

        db.beginTransaction()
        try {
            // 先删子表再删父表。开着外键时顺序反了会触发级联删除，
            // 虽然后果一样（都要清空），但显式顺序更可控、迁移后也不会踩到新约束。
            listOf("checks", "day_notes", "day_skips", "day_measurements", "weekly_reviews", "settings", "habits")
                .forEach { db.delete(it, null, null) }
            data.habits.forEach { db.insert("habits", null, it.toValues()) }
            data.checks.forEach { db.insert("checks", null, it.toValues()) }
            data.notes.forEach { db.insert("day_notes", null, it.toValues()) }
            data.skips.forEach { db.insert("day_skips", null, it.toValues()) }
            data.measurements.forEach { db.insert("day_measurements", null, it.toValues()) }
            data.reviews.forEach { db.insert("weekly_reviews", null, it.toValues()) }
            data.settings.forEach { (k, v) ->
                db.insert("settings", null, ContentValues().apply {
                    put("key", k); put("value", v)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.applyAll(data.settings)
        ReminderScheduler.reschedule(appContext)
        changed()
    }
}

private fun <T> Cursor.map(transform: (Cursor) -> T): List<T> {
    val result = mutableListOf<T>()
    while (moveToNext()) result += transform(this)
    return result
}

private fun Cursor.str(name: String): String? =
    if (isNull(getColumnIndexOrThrow(name))) null else getString(getColumnIndexOrThrow(name))

private fun Cursor.int(name: String): Int = getInt(getColumnIndexOrThrow(name))
private fun Cursor.long(name: String): Long = getLong(getColumnIndexOrThrow(name))
private fun Cursor.bool(name: String): Boolean = int(name) == 1

private fun Cursor.toHabit() = Habit(
    id = str("id")!!, name = str("name")!!, weeklyGoal = int("weekly_goal"), color = str("color")!!,
    icon = str("icon"), sortOrder = int("sort_order"), createdAt = long("created_at"),
    updatedAt = long("updated_at"), archivedAt = if (str("archived_at") == null) null else long("archived_at"),
    goalDirection = str("goal_direction") ?: "atLeast", dailyTarget = int("daily_target"),
    partialStreak = bool("partial_streak"), allowOvershoot = bool("allow_overshoot"),
    measureUnit = str("measure_unit"), trackDuration = bool("track_duration"),
    skipWeekdays = str("skip_weekdays"), reminderTime = str("reminder_time"),
    cue = str("cue"), identityStatement = str("identity_statement")
)

private fun Cursor.toCheck() = Check(
    habitId = str("habit_id")!!, date = str("date")!!, count = int("count"),
    createdAt = long("created_at"), updatedAt = long("updated_at")
)

private fun Cursor.toNote() = DayNote(
    habitId = str("habit_id")!!, date = str("date")!!, note = str("note")!!,
    createdAt = long("created_at"), updatedAt = long("updated_at")
)

private fun Cursor.toSkip() = DaySkip(habitId = str("habit_id")!!, date = str("date")!!, createdAt = long("created_at"))

private fun Cursor.toMeasurement() = DayMeasurement(
    habitId = str("habit_id")!!, date = str("date")!!,
    value = if (isNull(getColumnIndexOrThrow("value"))) null else getDouble(getColumnIndexOrThrow("value")),
    durationSeconds = if (isNull(getColumnIndexOrThrow("duration_seconds"))) null else int("duration_seconds"),
    createdAt = long("created_at"), updatedAt = long("updated_at")
)

private fun Cursor.toReview() = WeeklyReview(
    id = str("id")!!, weekStartDate = str("week_start_date")!!, wentWell = str("went_well"),
    didntWork = str("didnt_work"), nextWeekFocus = str("next_week_focus"),
    mood = if (isNull(getColumnIndexOrThrow("mood"))) null else int("mood"),
    createdAt = long("created_at"), updatedAt = long("updated_at")
)

private fun Habit.toValues() = ContentValues().apply {
    put("id", id); put("name", name); put("weekly_goal", weeklyGoal); put("color", color)
    put("icon", icon); put("sort_order", sortOrder); put("created_at", createdAt); put("updated_at", updatedAt)
    put("archived_at", archivedAt); put("goal_direction", goalDirection); put("daily_target", dailyTarget)
    put("partial_streak", if (partialStreak) 1 else 0); put("allow_overshoot", if (allowOvershoot) 1 else 0)
    put("measure_unit", measureUnit); put("track_duration", if (trackDuration) 1 else 0)
    put("skip_weekdays", skipWeekdays); put("reminder_time", reminderTime); put("cue", cue)
    put("identity_statement", identityStatement)
}

private fun Check.toValues() = ContentValues().apply {
    put("id", UUID.randomUUID().toString()); put("habit_id", habitId); put("date", date)
    put("count", count); put("created_at", createdAt); put("updated_at", updatedAt)
}

private fun DayNote.toValues() = ContentValues().apply {
    put("id", UUID.randomUUID().toString()); put("habit_id", habitId); put("date", date)
    put("note", note); put("created_at", createdAt); put("updated_at", updatedAt)
}

private fun DaySkip.toValues() = ContentValues().apply {
    put("id", UUID.randomUUID().toString()); put("habit_id", habitId); put("date", date); put("created_at", createdAt)
}

private fun DayMeasurement.toValues() = ContentValues().apply {
    put("id", UUID.randomUUID().toString()); put("habit_id", habitId); put("date", date)
    put("value", value); put("duration_seconds", durationSeconds)
    put("created_at", createdAt); put("updated_at", updatedAt)
}

private fun WeeklyReview.toValues() = ContentValues().apply {
    put("id", id); put("week_start_date", weekStartDate); put("went_well", wentWell)
    put("didnt_work", didntWork); put("next_week_focus", nextWeekFocus); put("mood", mood)
    put("created_at", createdAt); put("updated_at", updatedAt)
}
