package com.xm.habit.data

/** Mirrors the original SevenGrid SQLite schema so backups stay interchangeable. */
data class Habit(
    val id: String,
    val name: String,
    val weeklyGoal: Int = 7,
    val color: String = "#1DC7B7",
    val icon: String? = null,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val archivedAt: Long? = null,
    val goalDirection: String = "atLeast", // atLeast | atMost
    val dailyTarget: Int = 1,
    val partialStreak: Boolean = true,
    val allowOvershoot: Boolean = false,
    val measureUnit: String? = null,
    val trackDuration: Boolean = false,
    val skipWeekdays: String? = null,
    val reminderTime: String? = null,
    val cue: String? = null,
    val identityStatement: String? = null
)

data class Check(
    val habitId: String,
    val date: String, // yyyy-MM-dd
    val count: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class DayNote(
    val habitId: String,
    val date: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class DaySkip(
    val habitId: String,
    val date: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class DayMeasurement(
    val habitId: String,
    val date: String,
    val value: Double? = null,
    val durationSeconds: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class WeeklyReview(
    val id: String,
    val weekStartDate: String,
    val wentWell: String? = null,
    val didntWork: String? = null,
    val nextWeekFocus: String? = null,
    val mood: Int? = null, // 1..5
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
