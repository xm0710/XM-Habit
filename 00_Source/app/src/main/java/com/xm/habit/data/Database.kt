package com.xm.habit.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

class DbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    companion object {
        const val DB_NAME = "sevengrid.db"
        const val DB_VERSION = 1
    }

    /**
     * SQLite 默认 `foreign_keys = OFF`，光在 CREATE TABLE 里写 ON DELETE CASCADE 是不生效的。
     *
     * ⚠️ 开启前必须保证 Repository 里所有写入都走 update-then-insert 而不是
     * CONFLICT_REPLACE —— REPLACE 的语义是 DELETE+INSERT，开外键后会级联删光该习惯的打卡。
     */
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        // DEFAULT 用 1/0 而不是 true/false：SQLite 3.23 才支持 TRUE/FALSE 字面量，
        // minSdk 24 的 SQLite 3.9 会把 true 当标识符，CREATE TABLE 直接失败。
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
                partial_streak integer DEFAULT 1 NOT NULL,
                allow_overshoot integer DEFAULT 0 NOT NULL,
                measure_unit text,
                track_duration integer DEFAULT 0 NOT NULL,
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

    /**
     * 增量迁移，**绝不允许 DROP TABLE 重建** —— 那会让所有用户的历史打卡瞬间清零。
     *
     * 每次改 schema 时：DB_VERSION +1，并在下面 when 分支补一条从 v(N-1) 到 v(N) 的 ALTER。
     * 迁移前自动留 .bak 文件，迁移写错还能手动找回。
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion >= newVersion) return

        runCatching {
            val src = File(db.path)
            if (src.exists()) src.copyTo(File(db.path + ".bak.$oldVersion"), overwrite = true)
        }

        var v = oldVersion
        while (v < newVersion) {
            when (v) {
                // 示例（v1 → v2 时取消注释）：
                // 1 -> db.execSQL("ALTER TABLE habits ADD COLUMN new_field text")
                else -> Unit
            }
            v++
        }
    }

    /**
     * 降级（装回旧版本）不能抛异常，否则 App 直接启动崩溃。
     * 当前 v1 是基线没有可回退字段；未来加字段时在这里 drop 对应列（SQLite 3.35+ 支持 DROP COLUMN）。
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        runCatching {
            val src = File(db.path)
            if (src.exists()) src.copyTo(File(db.path + ".bak.downgrade.$oldVersion"), overwrite = true)
        }
        // 不删任何数据，仅把 schema 版本号降回旧值。旧版 App 读到多出来的列会忽略。
        db.version = newVersion
    }
}
