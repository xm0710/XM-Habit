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
        val notes: String
    )

    /** 从 tag 名解析 versionCode，如 v1.14.0 -> 11400；解析失败返回 -1。 */
    fun parseVersionCode(tag: String): Int {
        val digits = tag.trim().trimStart('v', 'V')
        val parts = digits.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty()) return -1
        val major = parts.getOrNull(0) ?: 0
        val minor = parts.getOrNull(1) ?: 0
        val patch = parts.getOrNull(2) ?: 0
        return major * 10000 + minor * 100 + patch
    }

    /** 是否有新版本。远程 code 大于本地 code 才提示。 */
    fun hasUpdate(remoteCode: Int, localCode: Int): Boolean = remoteCode > localCode && remoteCode > 0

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
                when (json[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    else -> sb.append(json[i + 1])
                }
                i += 2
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
        // 没有 APK 时给个空串，调用方据此提示"该版本无 APK"
        return Release(tag, code, apkUrl ?: "", notes)
    }

    /** 构造 GitHub Releases API 地址。repo 格式：owner/name。 */
    fun apiUrl(repo: String): String =
        "https://api.github.com/repos/${repo.trim().trim('/')}/releases/latest"
}
