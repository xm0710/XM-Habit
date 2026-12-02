package com.xm.habit.domain

/**
 * 备份导入校验纯逻辑（不依赖 Android，可 JVM 单元测试）。
 * 校验失败抛出 [BackupValidationException]，携带面向用户的中文原因。
 */
object BackupValidator {

    /** 文件大小上限：50 MB（与 ImportExport.MAX_IMPORT_BYTES 保持一致）。 */
    const val MAX_SIZE_BYTES = 50L * 1024 * 1024

    val REQUIRED_JSON_KEYS = listOf("version", "habits", "checks", "notes", "skips", "measurements", "reviews", "settings")
    val REQUIRED_CSV_FILES = listOf("habits.csv", "checks.csv", "reviews.csv")

    /** 校验 JSON 文本。允许的来源：xmhabit（新标识）或无 app 字段的旧版 SevenGrid 备份（保持互通）。 */
    @Throws(BackupValidationException::class)
    fun validateJson(text: String) {
        if (text.isBlank()) throw BackupValidationException("文件为空或无法读取")
        if (text.toByteArray(Charsets.UTF_8).size > MAX_SIZE_BYTES) throw BackupValidationException("文件过大（上限 50 MB）")
        val lower = text.lowercase()
        REQUIRED_JSON_KEYS.forEach { key ->
            if (!lower.contains("\"$key\"")) throw BackupValidationException("备份文件结构不完整：缺少 $key")
        }
        // 若显式声明了 app 且不是本 App/旧版，则拒绝
        val appMatch = Regex("\"app\"\\s*:\\s*\"([^\"]+)\"").find(text)
        if (appMatch != null) {
            val app = appMatch.groupValues[1]
            if (app != "xmhabit" && app != "sevengrid") {
                throw BackupValidationException("非 XM Habit 备份文件（来源：$app）")
            }
        }
    }

    /** 校验 ZIP 内的 CSV 文件集合（传入条目名列表）。 */
    @Throws(BackupValidationException::class)
    fun validateCsvEntries(entryNames: List<String>) {
        val names = entryNames.map { it.substringAfterLast('/') }
        REQUIRED_CSV_FILES.forEach { required ->
            if (!names.contains(required)) throw BackupValidationException("CSV 备份缺少必需文件：$required")
        }
    }
}

class BackupValidationException(message: String) : IllegalArgumentException(message)
