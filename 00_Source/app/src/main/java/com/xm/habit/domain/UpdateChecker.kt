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
     * 排序规则：alpha < 同版本 beta < 同版本正式版。
     *   v1.22 alpha 2 -> 1220000
     *   v1.22-beta    -> 1220001
     *   v1.15.0-beta1 -> 1150001
     *   v1.15.0       -> 1150099
     * 解析失败返回 -1。
     *
     * ⚠️ alpha 必须单独给 0 档：旧实现里 alpha 不含 "beta"，落进了「正式版」分支
     * 拿到 99，于是 `1.22 alpha 2`(1220099) 比 `1.22 beta`(1220001) 还大——
     * 装了 alpha 的机器检查更新会一直被告知「已是最新」，永远收不到转 beta 的通知。
     */
    fun parseVersionCode(tag: String): Int {
        val clean = tag.trim().trimStart('v', 'V')
        val m = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""").find(clean) ?: return -1
        val major = m.groupValues[1].toIntOrNull() ?: 0
        val minor = m.groupValues[2].toIntOrNull() ?: 0
        val patch = m.groupValues[3].toIntOrNull() ?: 0
        if (major == 0 && minor == 0 && patch == 0) return -1

        val isAlpha = clean.contains("alpha", ignoreCase = true)
        val isBeta = clean.contains("beta", ignoreCase = true)
        val isRc = clean.contains("rc", ignoreCase = true)
        val betaNo = if (isBeta) {
            Regex("""beta[\s._-]*(\d+)""", RegexOption.IGNORE_CASE)
                .find(clean)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        } else {
            -1
        }
        val base = major * 10000 + minor * 100 + patch
        val suffix = when {
            isAlpha -> 0                    // 自测通道：永远排在 beta 之下
            betaNo >= 0 -> betaNo.coerceIn(1, 97)
            isRc -> 98                      // 预发布：仅在正式版之下，留一格给以后
            else -> 99
        }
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

    /**
     * 弹窗用的公告正文（用户规格）：最上面固定是「用户特殊交代的更新公告」；
     * 没有特殊交代时直接给更新内容；两种情况都**不显示「相对上一版本改了什么」**
     * ——那是 GitHub 自动生成的 diff，不是给人看的公告。
     *
     * 当前发布约定（release-apk.yml）：正文 = 用户公告 + `---` + 版本对比 + `---` + SHA。
     * 清洗规则（与实现逐条对应）：
     *  1. 滤掉 SHA-256 校验行（[displayNotes]）；
     *  2. 删掉「## 相对 xxx 改了什么」标题到下一个 `---`（或文末）的整段（[stripVersionDiff]）；
     *  3. 删掉一级标题行 `# xxx`——弹窗自己有「发现新版本」标题，留着是重复；
     *  4. 删掉裸 `---`：分隔线交给 Markdown 渲染器按内容自己排，残留的只会变成空行；
     *  5. 连续空行压成一行。
     *
     * 注意不能只靠「第一个 `---` 截断」：用户公告自己就可能带 `---`
     * （v1.21 公告正文里就有一条），那样会把公告后半截切掉。
     */
    fun dialogNotes(notes: String): String {
        // 先剔自动对比段（不能依赖正文里一定有 `---`），再清理标题与分隔线。
        // 旧实现用 `^##\s*相对\b`：Kotlin 的 \b 只认 ASCII，"相对 "后面不构成
        // 单词边界，中文场景永远匹配不上（审查 G2），这里改成不带 \b 的行首匹配。
        val noDiff = stripVersionDiff(displayNotes(notes))
        return noDiff.lines()
            .asSequence()
            .map { it.trimEnd() }
            .filterNot { it.trim().startsWith("# ") }   // 一级标题：弹窗自己有标题
            .filterNot { it.trim() == "---" }           // 裸分隔线交给 Markdown 渲染器
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /**
     * 删掉「## 相对 `xxx` 改了什么」标题到下一个 `---`（或文末）之间的自动对比段。
     * 逐行状态机，不依赖正则词边界；就算正文没有分隔线也能把整段吃到结尾。
     */
    private fun stripVersionDiff(text: String): String {
        val out = mutableListOf<String>()
        var skipping = false
        for (line in text.lines()) {
            val t = line.trim()
            if (Regex("""^##\s*相对.*改了什么""").containsMatchIn(t)) {
                skipping = true
                continue
            }
            if (skipping) {
                if (t == "---") skipping = false
                continue
            }
            out += line
        }
        return out.joinToString("\n")
    }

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
            // 普通通道**永不接收 alpha**：alpha 是自测包，只走 pickBestAlpha。
            // 不能只依赖 parseVersionCode 把 alpha 压到 0 档 —— 那只在「同基线」时有效。
            // 一旦 alpha 基线更高（如 1.23-alpha1 = 1230000 vs 1.22-beta2 = 1220002），
            // 数值反而更大，beta 用户会被悄无声息地推上一个自测包。这里必须显式排除。
            .filter { alphaSeq(it.tagName) < 0 }
            .maxByOrNull { it.versionCode }

    // ---------------- 开发者测试通道（alpha） ----------------

    /**
     * alpha 序号：`v1.22-alpha3` / `1.22 alpha 3` → 3；不含 alpha → -1。
     *
     * 为什么需要它：[parseVersionCode] 把所有 alpha 都压到 0 档（保证低于同版本 beta），
     * 于是 alpha2 和 alpha3 算出来一模一样，无法判断谁更新。开发者通道只能在
     * 版本基线之外再比一个序号。
     */
    fun alphaSeq(tag: String): Int {
        if (!tag.contains("alpha", ignoreCase = true)) return -1
        return Regex("""alpha[\s._-]*(\d+)""", RegexOption.IGNORE_CASE)
            .find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: 1
    }

    /**
     * tag 归一化：`v1.22-alpha3`、`1.22 alpha 3`、`1.22_alpha_3` 视为同一个版本。
     * 本地 versionName 和远端 tagName 写法不同，直接字符串比较会永远"不相等"。
     */
    private fun normTag(tag: String): String =
        tag.trim().trimStart('v', 'V').lowercase().replace(Regex("""[\s._-]+"""), "")

    /** 开发者通道排序键：先比版本基线，再比 alpha 序号（同基线内 alpha3 > alpha2）。 */
    private fun alphaRank(tag: String): Long =
        parseVersionCode(tag).toLong() * 1000L + alphaSeq(tag).coerceAtLeast(0)

    /** 开发者通道挑选：只在 alpha 系列里挑序号最高的那条。 */
    fun pickBestAlpha(json: String, baseUrl: String = "https://github.com"): Release? =
        splitTopLevelObjects(json)
            .mapNotNull { parseRelease(it, baseUrl) }
            .filter { it.apkUrl.isNotBlank() && alphaSeq(it.tagName) >= 0 }
            .maxByOrNull { alphaRank(it.tagName) }

    /**
     * 开发者通道是否该更新：
     *  - 远程不是 alpha → 不管；
     *  - 远程和本地就是同一个版本 → 不提示（否则每次检查都弹一次自己）；
     *  - 本地不是 alpha（beta/正式版）→ 允许切过去，这是自测的常规操作；
     *  - 本地也是 alpha → 同基线比序号，跨基线比版本。
     */
    fun hasAlphaUpdate(remote: Release, localTag: String): Boolean {
        val seq = alphaSeq(remote.tagName)
        if (seq < 0) return false
        if (normTag(remote.tagName) == normTag(localTag)) return false
        val localSeq = alphaSeq(localTag)
        if (localSeq < 0) return true
        val remoteBase = parseVersionCode(remote.tagName)
        val localBase = parseVersionCode(localTag)
        if (remoteBase != localBase) return remoteBase > localBase
        return seq > localSeq
    }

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
