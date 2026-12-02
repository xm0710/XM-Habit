package com.xm.habit.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupData(
    val version: Int = 1,
    val app: String = "xmhabit",
    val exportedAt: String = "",
    val habits: List<Habit> = emptyList(),
    val checks: List<Check> = emptyList(),
    val notes: List<DayNote> = emptyList(),
    val skips: List<DaySkip> = emptyList(),
    val measurements: List<DayMeasurement> = emptyList(),
    val reviews: List<WeeklyReview> = emptyList(),
    val settings: Map<String, String> = emptyMap()
)

object ImportExport {
    private const val MAX_IMPORT_BYTES = 50L * 1024 * 1024

    fun toJson(d: BackupData): String {
        val root = JSONObject()
        root.put("version", d.version)
        root.put("app", d.app)
        root.put("exportedAt", d.exportedAt)
        root.put("habits", JSONArray().also { a -> d.habits.forEach { a.put(jsonOf(it)) } })
        root.put("checks", JSONArray().also { a -> d.checks.forEach { a.put(jsonOf(it)) } })
        root.put("notes", JSONArray().also { a -> d.notes.forEach { a.put(jsonOf(it)) } })
        root.put("skips", JSONArray().also { a -> d.skips.forEach { a.put(jsonOf(it)) } })
        root.put("measurements", JSONArray().also { a -> d.measurements.forEach { a.put(jsonOf(it)) } })
        root.put("reviews", JSONArray().also { a -> d.reviews.forEach { a.put(jsonOf(it)) } })
        root.put("settings", JSONObject().also { o -> d.settings.forEach { (k, v) -> o.put(k, v) } })
        return root.toString(2)
    }

    fun fromJson(text: String): BackupData {
        com.xm.habit.domain.BackupValidator.validateJson(text)
        val root = JSONObject(text)
        val habits = array(root, "habits").map { o ->
            Habit(
                id = o.getString("id"), name = o.getString("name"),
                weeklyGoal = o.optInt("weeklyGoal", 7), color = o.optString("color", "#1DC7B7"),
                icon = ns(o, "icon"), sortOrder = o.optInt("sortOrder", 0),
                createdAt = o.optLong("createdAt", 0), updatedAt = o.optLong("updatedAt", 0),
                archivedAt = if (o.isNull("archivedAt")) null else o.getLong("archivedAt"),
                goalDirection = o.optString("goalDirection", "atLeast"),
                dailyTarget = o.optInt("dailyTarget", 1),
                partialStreak = o.optBoolean("partialStreak", true),
                allowOvershoot = o.optBoolean("allowOvershoot", false),
                measureUnit = ns(o, "measureUnit"), trackDuration = o.optBoolean("trackDuration", false),
                skipWeekdays = ns(o, "skipWeekdays"), reminderTime = ns(o, "reminderTime"),
                cue = ns(o, "cue"), identityStatement = ns(o, "identityStatement")
            )
        }
        val checks = array(root, "checks").map { o ->
            Check(o.getString("habitId"), o.getString("date"), o.optInt("count", 1),
                o.optLong("createdAt", 0), o.optLong("updatedAt", 0))
        }
        val notes = array(root, "notes").map { o ->
            DayNote(o.getString("habitId"), o.getString("date"), o.optString("note", ""),
                o.optLong("createdAt", 0), o.optLong("updatedAt", 0))
        }
        val skips = array(root, "skips").map { o ->
            DaySkip(o.getString("habitId"), o.getString("date"), o.optLong("createdAt", 0))
        }
        val measurements = array(root, "measurements").map { o ->
            DayMeasurement(o.getString("habitId"), o.getString("date"),
                if (o.isNull("value")) null else o.getDouble("value"),
                if (o.isNull("durationSeconds")) null else o.getInt("durationSeconds"),
                o.optLong("createdAt", 0), o.optLong("updatedAt", 0))
        }
        val reviews = array(root, "reviews").map { o ->
            WeeklyReview(o.getString("id"), o.getString("weekStartDate"), ns(o, "wentWell"),
                ns(o, "didntWork"), ns(o, "nextWeekFocus"),
                if (o.isNull("mood")) null else o.getInt("mood"),
                o.optLong("createdAt", 0), o.optLong("updatedAt", 0))
        }
        val settings = mutableMapOf<String, String>()
        root.optJSONObject("settings")?.keys()?.forEach { key -> settings[key] = root.getJSONObject("settings").getString(key) }
        return BackupData(root.optInt("version", 1), root.optString("app", "xmhabit"), root.optString("exportedAt", ""),
            habits, checks, notes, skips, measurements, reviews, settings)
    }

    fun exportJson(context: Context, uri: Uri, data: BackupData) {
        context.contentResolver.openOutputStream(uri)?.use { it.write(toJson(data).toByteArray(Charsets.UTF_8)) }
    }

    fun importJson(context: Context, uri: Uri): BackupData {
        val text = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = StringBuilder()
            val chunk = CharArray(8192)
            val reader = input.bufferedReader(Charsets.UTF_8)
            while (true) {
                val n = reader.read(chunk)
                if (n < 0) break
                if (buf.length + n > MAX_IMPORT_BYTES) {
                    throw IllegalArgumentException("备份文件过大（上限 ${MAX_IMPORT_BYTES / 1024 / 1024}MB）")
                }
                buf.append(chunk, 0, n)
            }
            buf.toString()
        } ?: throw IllegalArgumentException("Cannot read file")
        return fromJson(text)
    }

    fun exportCsvZip(context: Context, uri: Uri, data: BackupData) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out).use { zip ->
                fun write(name: String, rows: List<List<Any?>>) {
                    zip.putNextEntry(ZipEntry(name))
                    rows.forEach { row -> zip.write(row.joinToString(",") { csv(it) }.toByteArray(Charsets.UTF_8)); zip.write('\n'.code) }
                    zip.closeEntry()
                }
                write("habits.csv", listOf(listOf("id", "name", "weeklyGoal", "color", "icon", "sortOrder", "createdAt", "updatedAt", "archivedAt", "goalDirection", "dailyTarget", "partialStreak", "allowOvershoot", "measureUnit", "trackDuration", "skipWeekdays", "reminderTime", "cue", "identityStatement")) +
                    data.habits.map { listOf(it.id, it.name, it.weeklyGoal, it.color, it.icon, it.sortOrder, it.createdAt, it.updatedAt, it.archivedAt, it.goalDirection, it.dailyTarget, it.partialStreak, it.allowOvershoot, it.measureUnit, it.trackDuration, it.skipWeekdays, it.reminderTime, it.cue, it.identityStatement) })
                write("checks.csv", listOf(listOf("habitId", "date", "count", "createdAt", "updatedAt")) +
                    data.checks.map { listOf(it.habitId, it.date, it.count, it.createdAt, it.updatedAt) })
                write("notes.csv", listOf(listOf("habitId", "date", "note", "createdAt", "updatedAt")) +
                    data.notes.map { listOf(it.habitId, it.date, it.note, it.createdAt, it.updatedAt) })
                write("skips.csv", listOf(listOf("habitId", "date", "createdAt")) +
                    data.skips.map { listOf(it.habitId, it.date, it.createdAt) })
                write("measurements.csv", listOf(listOf("habitId", "date", "value", "durationSeconds", "createdAt", "updatedAt")) +
                    data.measurements.map { listOf(it.habitId, it.date, it.value, it.durationSeconds, it.createdAt, it.updatedAt) })
                write("reviews.csv", listOf(listOf("id", "weekStartDate", "wentWell", "didntWork", "nextWeekFocus", "mood", "createdAt", "updatedAt")) +
                    data.reviews.map { listOf(it.id, it.weekStartDate, it.wentWell, it.didntWork, it.nextWeekFocus, it.mood, it.createdAt, it.updatedAt) })
                write("settings.csv", listOf(listOf("key", "value")) + data.settings.map { listOf(it.key, it.value) })
            }
        }
    }

    fun importCsvZip(context: Context, uri: Uri): BackupData {
        val tables = mutableMapOf<String, List<Map<String, String>>>()
        var totalBytes = 0L
        context.contentResolver.openInputStream(uri)?.use { input: InputStream ->
            ZipInputStream(input).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.substringAfterLast('/')
                    if (name.endsWith(".csv")) {
                        // 不能信任 entry.size —— zip 头里的值可以被伪造成 -1/0 绕过上限。
                        // 按实际读到的字符数实时累计，超 50MB 立刻中止。
                        val sb = StringBuilder()
                        val chunk = CharArray(8192)
                        val reader = zip.bufferedReader(Charsets.UTF_8)
                        while (true) {
                            val n = reader.read(chunk)
                            if (n < 0) break
                            totalBytes += n
                            if (totalBytes > MAX_IMPORT_BYTES) {
                                throw IllegalArgumentException("备份文件过大（上限 ${MAX_IMPORT_BYTES / 1024 / 1024}MB）")
                            }
                            sb.append(chunk, 0, n)
                        }
                        tables[name] = parseCsv(sb.toString())
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: throw IllegalArgumentException("无法读取文件")
        com.xm.habit.domain.BackupValidator.validateCsvEntries(tables.keys.toList())

        fun rows(name: String) = tables[name] ?: emptyList()
        fun s(r: Map<String, String>, k: String) = r[k]?.takeIf { it.isNotEmpty() }
        fun req(r: Map<String, String>, k: String): String =
            s(r, k) ?: throw IllegalArgumentException("备份文件缺少 $k 列或该列为空")
        fun i(r: Map<String, String>, k: String, d: Int = 0) = r[k]?.toIntOrNull() ?: d
        fun l(r: Map<String, String>, k: String) = r[k]?.toLongOrNull() ?: 0L
        fun b(r: Map<String, String>, k: String, d: Boolean = false) = r[k]?.toBooleanStrictOrNull() ?: d

        return BackupData(
            exportedAt = java.time.Instant.now().toString(),
            habits = rows("habits.csv").map { r ->
                Habit(req(r, "id"), s(r, "name") ?: "", i(r, "weeklyGoal", 7), s(r, "color") ?: "#1DC7B7",
                    s(r, "icon"), i(r, "sortOrder"), l(r, "createdAt"), l(r, "updatedAt"),
                    r["archivedAt"]?.toLongOrNull(), s(r, "goalDirection") ?: "atLeast", i(r, "dailyTarget", 1),
                    b(r, "partialStreak", true), b(r, "allowOvershoot"), s(r, "measureUnit"), b(r, "trackDuration"),
                    s(r, "skipWeekdays"), s(r, "reminderTime"), s(r, "cue"), s(r, "identityStatement"))
            },
            checks = rows("checks.csv").map { r -> Check(req(r, "habitId"), req(r, "date"), i(r, "count", 1), l(r, "createdAt"), l(r, "updatedAt")) },
            notes = rows("notes.csv").map { r -> DayNote(req(r, "habitId"), req(r, "date"), s(r, "note") ?: "", l(r, "createdAt"), l(r, "updatedAt")) },
            skips = rows("skips.csv").map { r -> DaySkip(req(r, "habitId"), req(r, "date"), l(r, "createdAt")) },
            measurements = rows("measurements.csv").map { r ->
                DayMeasurement(req(r, "habitId"), req(r, "date"), r["value"]?.toDoubleOrNull(),
                    r["durationSeconds"]?.toIntOrNull(), l(r, "createdAt"), l(r, "updatedAt"))
            },
            reviews = rows("reviews.csv").map { r ->
                WeeklyReview(req(r, "id"), req(r, "weekStartDate"), s(r, "wentWell"), s(r, "didntWork"),
                    s(r, "nextWeekFocus"), r["mood"]?.toIntOrNull(), l(r, "createdAt"), l(r, "updatedAt"))
            },
            settings = rows("settings.csv").associate { r -> (r["key"] ?: "") to (r["value"] ?: "") }
        )
    }

    private fun array(root: JSONObject, key: String): List<JSONObject> {
        val a = root.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun ns(o: JSONObject, key: String): String? = if (o.isNull(key)) null else o.optString(key, "")

    private fun jsonOf(h: Habit) = JSONObject().apply {
        put("id", h.id); put("name", h.name); put("weeklyGoal", h.weeklyGoal); put("color", h.color)
        put("icon", h.icon); put("sortOrder", h.sortOrder); put("createdAt", h.createdAt); put("updatedAt", h.updatedAt)
        put("archivedAt", h.archivedAt); put("goalDirection", h.goalDirection); put("dailyTarget", h.dailyTarget)
        put("partialStreak", h.partialStreak); put("allowOvershoot", h.allowOvershoot)
        put("measureUnit", h.measureUnit); put("trackDuration", h.trackDuration)
        put("skipWeekdays", h.skipWeekdays); put("reminderTime", h.reminderTime)
        put("cue", h.cue); put("identityStatement", h.identityStatement)
    }

    private fun jsonOf(c: Check) = JSONObject().apply {
        put("habitId", c.habitId); put("date", c.date); put("count", c.count)
        put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
    }

    private fun jsonOf(n: DayNote) = JSONObject().apply {
        put("habitId", n.habitId); put("date", n.date); put("note", n.note)
        put("createdAt", n.createdAt); put("updatedAt", n.updatedAt)
    }

    private fun jsonOf(s: DaySkip) = JSONObject().apply {
        put("habitId", s.habitId); put("date", s.date); put("createdAt", s.createdAt)
    }

    private fun jsonOf(m: DayMeasurement) = JSONObject().apply {
        put("habitId", m.habitId); put("date", m.date); put("value", m.value)
        put("durationSeconds", m.durationSeconds); put("createdAt", m.createdAt); put("updatedAt", m.updatedAt)
    }

    private fun jsonOf(r: WeeklyReview) = JSONObject().apply {
        put("id", r.id); put("weekStartDate", r.weekStartDate); put("wentWell", r.wentWell)
        put("didntWork", r.didntWork); put("nextWeekFocus", r.nextWeekFocus); put("mood", r.mood)
        put("createdAt", r.createdAt); put("updatedAt", r.updatedAt)
    }

    private fun csv(value: Any?): String {
        val raw = value?.toString() ?: ""
        return "\"" + raw.replace("\"", "\"\"") + "\""
    }

    /**
     * CSV 解析。
     *
     * ⚠️ 必须按字符扫描，不能用 `lineSequence()` 逐行切：
     * `csv()` 会把笔记里的换行原样写进引号内，逐行切会把一条笔记拆成多行，
     * 导致列错位、内容串到下一个习惯。这里用状态机让引号内的 \n / \r 原样保留。
     */
    private fun parseCsv(text: String): List<Map<String, String>> {
        val records = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0

        while (i < text.length) {
            val c = text[i]
            when {
                quoted -> when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                        field.append('"'); i++          // 转义引号 ""
                    }
                    c == '"' -> quoted = false
                    else -> field.append(c)             // 含 \n / \r 原样保留
                }
                c == '"' && field.isEmpty() -> quoted = true
                c == ',' -> { row += field.toString(); field.clear() }
                c == '\n' -> {
                    row += field.toString(); field.clear()
                    if (row.any { it.isNotEmpty() }) records += row.toList()
                    row.clear()
                }
                c == '\r' -> Unit                        // 等后面的 \n
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            if (row.any { it.isNotEmpty() }) records += row.toList()
        }

        if (records.isEmpty()) return emptyList()
        val header = records.first()
        return records.drop(1).map { values ->
            header.mapIndexed { index, key -> key to (values.getOrNull(index) ?: "") }.toMap()
        }
    }
}
