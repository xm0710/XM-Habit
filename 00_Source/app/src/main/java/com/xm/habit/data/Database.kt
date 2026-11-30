package com.xm.habit.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    companion object {
        const val DB_NAME = "sevengrid.db"
        const val DB_VERSION = 1
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE habits (
                id text PRIMARY KEY NOT NULL,
                name text NOT NULL,
                weekly_goal integer DEFAULT 7 NOT NULL,
                color text NOT NULL,
                icon text,
                sort_order integer DEFAULT 0 NOT NULL,
                created_at integer NOT NULL,
                updated_at integer NOT NULL,
                archived_at integer,
                goal_direction text DEFAULT 'atLeast' NOT NULL,
                daily_target integer DEFAULT 1 NOT NULL,
                partial_streak integer DEFAULT true NOT NULL,
                allow_overshoot integer DEFAULT false NOT NULL,
                measure_unit text,
                track_duration integer DEFAULT false NOT NULL,
                skip_weekdays text,
                reminder_time text,
                cue text,
                identity_statement text
            )"""
        )
        db.execSQL(
            """CREATE TABLE checks (
                id text PRIMARY KEY NOT NULL,
                habit_id text NOT NULL,
                date text NOT NULL,
                count integer DEFAULT 1 NOT NULL,
                created_at integer NOT NULL,
                updated_at integer NOT NULL,
                FOREIGN KEY (habit_id) REFERENCES habits(id) ON DELETE cascade
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX checks_habit_date_uq ON checks(habit_id, date)")
        db.execSQL("CREATE INDEX checks_date_idx ON checks(date)")
        db.execSQL(
            """CREATE TABLE day_notes (
                id text PRIMARY KEY NOT NULL,
                habit_id text NOT NULL,
                date text NOT NULL,
                note text NOT NULL,
                created_at integer NOT NULL,
                updated_at integer NOT NULL,
                FOREIGN KEY (habit_id) REFERENCES habits(id) ON DELETE cascade
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX day_notes_habit_date_uq ON day_notes(habit_id, date)")
        db.execSQL(
            """CREATE TABLE day_skips (
                id text PRIMARY KEY NOT NULL,
                habit_id text NOT NULL,
                date text NOT NULL,
                created_at integer NOT NULL,
                FOREIGN KEY (habit_id) REFERENCES habits(id) ON DELETE cascade
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX day_skips_habit_date_uq ON day_skips(habit_id, date)")
        db.execSQL(
            """CREATE TABLE day_measurements (
                id text PRIMARY KEY NOT NULL,
                habit_id text NOT NULL,
                date text NOT NULL,
                value real,
                duration_seconds integer,
                created_at integer NOT NULL,
                updated_at integer NOT NULL,
                FOREIGN KEY (habit_id) REFERENCES habits(id) ON DELETE cascade
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX day_measurements_habit_date_uq ON day_measurements(habit_id, date)")
        db.execSQL(
            """CREATE TABLE weekly_reviews (
                id text PRIMARY KEY NOT NULL,
                week_start_date text NOT NULL,
                went_well text,
                didnt_work text,
                next_week_focus text,
                mood integer,
                created_at integer NOT NULL,
                updated_at integer NOT NULL
            )"""
        )
        db.execSQL("CREATE UNIQUE INDEX weekly_reviews_week_uq ON weekly_reviews(week_start_date)")
        db.execSQL("CREATE TABLE settings (key text PRIMARY KEY NOT NULL, value text)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        listOf("habits", "checks", "day_notes", "day_skips", "day_measurements", "weekly_reviews", "settings")
            .forEach { db.execSQL("DROP TABLE IF EXISTS $it") }
        onCreate(db)
    }
}
