package com.xm.habit.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.xm.habit.widget.ReminderScheduler
import com.xm.habit.widget.WidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

class Repository(context: Context) {
    private val appContext = context.applicationContext
    private val helper = DbHelper(appContext)
    private val db get() = helper.writableDatabase
    val prefs = Prefs(appContext)

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun changed() {
        _version.value++
        WidgetUpdater.update(appContext)
        ReminderScheduler.reschedule(appContext)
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

    fun saveHabit(h: Habit) {
        db.insertWithOnConflict("habits", null, h.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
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
        changed()
    }

    fun deleteHabit(id: String) {
        db.delete("habits", "id=?", arrayOf(id))
        listOf("checks", "day_notes", "day_skips", "day_measurements").forEach {
            db.delete(it, "habit_id=?", arrayOf(id))
        }
        changed()
    }

    fun reorderHabits(ids: List<String>) {
        ids.forEachIndexed { index, id ->
            val values = ContentValues().apply { put("sort_order", index) }
            db.update("habits", values, "id=?", arrayOf(id))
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
        if (count <= 0) {
            db.delete("checks", "habit_id=? AND date=?", arrayOf(habitId, date))
        } else {
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("habit_id", habitId)
                put("date", date)
                put("count", count)
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertWithOnConflict("checks", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
        changed()
    }

    /** 打卡：点击逐次累加到每日目标封顶，再点归零（统一走领域逻辑）。 */
    fun cycleCheck(habitId: String, date: String) {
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
            val values = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("habit_id", habitId)
                put("date", date)
                put("note", text.trim())
                put("created_at", now)
                put("updated_at", now)
            }
            db.insertWithOnConflict("day_notes", null, values, SQLiteDatabase.CONFLICT_REPLACE)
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
        if (skipped) {
            val values = ContentValues().apply {
                put("id", UUID.randomUUID().toString())
                put("habit_id", habitId)
                put("date", date)
                put("created_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("day_skips", null, values, SQLiteDatabase.CONFLICT_REPLACE)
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
        val values = ContentValues().apply {
            put("id", UUID.randomUUID().toString())
            put("habit_id", m.habitId)
            put("date", m.date)
            put("value", m.value)
            put("duration_seconds", m.durationSeconds)
            put("created_at", m.createdAt)
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("day_measurements", null, values, SQLiteDatabase.CONFLICT_REPLACE)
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
        db.insertWithOnConflict("weekly_reviews", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        changed()
    }

    fun deleteReview(id: String) {
        db.delete("weekly_reviews", "id=?", arrayOf(id))
        changed()
    }

    // ---------- settings & backup ----------

    fun setting(key: String, default: String = ""): String {
        db.query("settings", null, "key=?", arrayOf(key), null, null, null).use { c ->
            if (c.moveToFirst()) return c.getString(c.getColumnIndexOrThrow("value"))
        }
        return default
    }

    fun setSetting(key: String, value: String) {
        val values = ContentValues().apply { put("key", key); put("value", value) }
        db.insertWithOnConflict("settings", null, values, SQLiteDatabase.CONFLICT_REPLACE)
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
        db.beginTransaction()
        try {
            listOf("habits", "checks", "day_notes", "day_skips", "day_measurements", "weekly_reviews", "settings")
                .forEach { db.delete(it, null, null) }
            data.habits.forEach { db.insert("habits", null, it.toValues()) }
            data.checks.forEach { db.insert("checks", null, it.toValues()) }
            data.notes.forEach { db.insert("day_notes", null, it.toValues()) }
            data.skips.forEach { db.insert("day_skips", null, it.toValues()) }
            data.measurements.forEach { db.insert("day_measurements", null, it.toValues()) }
            data.reviews.forEach { db.insert("weekly_reviews", null, it.toValues()) }
            data.settings.forEach { (k, v) ->
                db.insertWithOnConflict("settings", null, ContentValues().apply {
                    put("key", k); put("value", v)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.applyAll(data.settings)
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
