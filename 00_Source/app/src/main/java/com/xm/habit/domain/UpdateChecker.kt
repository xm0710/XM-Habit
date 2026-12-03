package com.xm.habit.domain

/**
 * 线上更新纯逻辑（不依赖 Android，可 JVM 单测）。
 * 解析 GitHub Releases latest 的最小 JSON，提取版本号与 APK 下载地址。
 */
object UpdateChecker {

    data class Release(
        val tagName: String,
        val versionCode: Int,
        val apkUrl: String,
        val notes: String,
        /** APK 的 SHA-256（release-apk.yml 发布时追加到正文，历史版本为空串）。 */
        val sha: String = ""
    )

    /**
     * 从 tag / versionName 解析可比较的版本号。
     *
     * 版本策略：未敲定正式版前统一走 beta，如 `1.15.0 beta 1`。
     * 排序规则：同版本号的正式版高于其任意 beta。
     *   v1.15.0-beta1  -> 1150001
     *   v1.15.0 beta 2 -> 1150002
     *   v1.15.0        -> 1150099
     * 解析失败返回 -1。
     */
    fun parseVersionCode(tag: String): Int {
        val clean = tag.trim().trimStart('v', 'V')
        val m = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""").find(clean) ?: return -1
        val major = m.groupValues[1].toIntOrNull() ?: 0
        val minor = m.groupValues[2].toIntOrNull() ?: 0
        val patch = m.groupValues[3].toIntOrNull() ?: 0
        if (major == 0 && minor == 0 && patch == 0) return -1

        val isBeta = clean.contains("beta", ignoreCase = true)
        val betaNo = if (isBeta) {
            Regex("""beta[\s._-]*(\d+)""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        } else {
            -1
        }
        val base = major * 10000 + minor * 100 + patch
        val suffix = if (betaNo < 0) 99 else betaNo.coerceIn(1, 98)
        return base * 100 + suffix
    }

    /** 内置发布仓库（锁定，用户不可修改）。 */
    const val REPO = "xm0710/XM-Habit"

    /** 是否有新版本。远程 code 大于本地 code 才提示。 */
    fun hasUpdate(remoteCode: Int, localCode: Int): Boolean = remoteCode > localCode && remoteCode > 0

    /**
     * 更新公告展示文本：Release 正文去掉「SHA-256: …」校验行（那是给下载校验用的，
     * 不该出现在用户看的公告里），再掐掉首尾空白。
     */
    fun displayNotes(notes: String): String =
        notes.split('\n')
            .filterNot { SHA_LINE.containsMatchIn(it) }
            .joinToString("\n")
            .trim()

    /** Release 正文里的校验行：SHA-256 + 64 位十六进制。 */
    private val SHA_LINE = Regex("""SHA-256[:\s]*[0-9a-fA-F]{64}""", RegexOption.IGNORE_CASE)

    /** 极简 JSON 字符串取值（转义引号按普通字符处理，GitHub 返回为标准 JSON）。 */
    private fun stringField(json: String, key: String): String? {
        val marker = "\"$key\""
        val idx = json.indexOf(marker)
        if (idx < 0) return null
        val afterKey = json.indexOf(':', idx + marker.length)
        if (afterKey < 0) return null
        var i = afterKey + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length || json[i] != '"') return null
        i++
        val sb = StringBuilder()
        while (i < json.length) {
            val c = json[i]
            if (c == '\\' && i + 1 < json.length) {
                when (val n = json[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    // 原来把 \uXXXX 当成普通的 "uXXXX" 原样追加，带中文转义的 release notes 会乱码
                    'u' -> {
                        val hex = if (i + 6 <= json.length) json.substring(i + 2, i + 6) else ""
                        val cp = hex.toIntOrNull(16)
                        if (cp != null && cp in 0..0xFFFF) {
                            sb.append(cp.toChar())
                            i += 6
                        } else {
                            sb.append(n)
                            i += 2
                        }
                    }
                    else -> { sb.append(n); i += 2 }
                }
                continue
            }
            if (c == '"') break
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    /**
     * 解析 GitHub releases/latest 响应。
     * @param json API 返回的 JSON 文本
     * @param baseUrl 用于把相对下载地址补全（GitHub 返回绝对地址时忽略）
     */
    fun parseRelease(json: String, baseUrl: String = "https://github.com"): Release? {
        val tag = stringField(json, "tag_name") ?: return null
        val code = parseVersionCode(tag)
        if (code < 0) return null

        // 找第一个 .apk 的 browser_download_url
        var apkUrl: String? = null
        var searchFrom = 0
        while (true) {
            val idx = json.indexOf("\"browser_download_url\"", searchFrom)
            if (idx < 0) break
            val url = stringField(json.substring(idx), "browser_download_url")
            if (url != null && url.endsWith(".apk", ignoreCase = true)) {
                apkUrl = if (url.startsWith("http")) url else baseUrl.trimEnd('/') + "/" + url.trimStart('/')
                break
            }
            searchFrom = idx + 22
        }
        val notes = stringField(json, "body") ?: ""
        // 下载校验用：工作流发布时在正文追加的 APK SHA-256（大小写不敏感）
        val sha = Regex("SHA-256[:\\\\s]+([0-9a-fA-F]{64})").find(notes)?.groupValues?.get(1)?.lowercase() ?: ""
        // 没有 APK 时给个空串，调用方据此提示"该版本无 APK"
        return Release(tag, code, apkUrl ?: "", notes, sha)
    }

    /** 构造 GitHub Releases API 地址。repo 格式：owner/name。 */
    fun apiUrl(repo: String): String =
        "https://api.github.com/repos/${repo.trim().trim('/')}/releases?per_page=20"

    /**
     * 从 releases 列表（JSON 数组）里挑出版本号最高且带 APK 附件的条目。
     *
     * 为什么不用 /releases/latest：该接口**不返回预发布版本**，而 beta 版正是预发布，
     * 用它会导致 beta 用户永远收不到更新。
     */
    fun pickBest(json: String, baseUrl: String = "https://github.com"): Release? =
        splitTopLevelObjects(json)
            .mapNotNull { parseRelease(it, baseUrl) }
            .filter { it.apkUrl.isNotBlank() }
            .maxByOrNull { it.versionCode }

    /** 把 JSON 数组拆成顶层对象（跳过字符串内的括号，能正确处理转义引号）。 */
    private fun splitTopLevelObjects(json: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false
        for (i in json.indices) {
            val c = json[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        out += json.substring(start, i + 1)
                        start = -1
                    }
                }
            }
        }
        return out
    }
}
