package com.xm.habit

import com.xm.habit.domain.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 线上更新纯逻辑测试：版本比较、GitHub Releases JSON 解析、API 地址构造。 */
class UpdateTest {

    @Test
    fun `version code parsing from tags`() {
        assertEquals(1140099, UpdateChecker.parseVersionCode("v1.14.0"))
        assertEquals(1130099, UpdateChecker.parseVersionCode("1.13.0"))
        assertEquals(1020099, UpdateChecker.parseVersionCode("v1.2.0"))
        assertEquals(1010199, UpdateChecker.parseVersionCode("V1.1.1"))
        assertEquals(-1, UpdateChecker.parseVersionCode("latest"))
        // beta 版本策略：beta 序号递增，同版本正式版高于所有 beta
        assertEquals(1150001, UpdateChecker.parseVersionCode("v1.15.0-beta1"))
        assertEquals(1150002, UpdateChecker.parseVersionCode("V1.15.0 beta 2"))
        assertEquals(1150099, UpdateChecker.parseVersionCode("v1.15.0"))
        // v1.21 起用户拍板：测试期不带补丁位与序号（v1.21-beta），补丁位按 0 处理
        assertEquals(1210001, UpdateChecker.parseVersionCode("v1.21-beta"))
        assertEquals(1210001, UpdateChecker.parseVersionCode("1.21 beta"))
        assertEquals(1210099, UpdateChecker.parseVersionCode("v1.21"))
    }

    @Test
    fun `alpha sorts below beta so self-test builds can upgrade`() {
        // 回归守卫：alpha 不含 "beta"，旧实现会掉进「正式版」分支拿 99，
        // 于是 1.22 alpha 2 (1220099) 比 1.22 beta (1220001) 还大，
        // 装了 alpha 的机器检查更新永远显示「已是最新」，收不到转 beta 的通知。
        assertEquals(1220000, UpdateChecker.parseVersionCode("1.22 alpha 2"))
        assertEquals(1220000, UpdateChecker.parseVersionCode("1.22 alpha"))
        assertEquals(1220001, UpdateChecker.parseVersionCode("1.22 beta"))
        assertEquals(1220099, UpdateChecker.parseVersionCode("1.22"))
        assertTrue(
            "同版本 beta 必须大于 alpha",
            UpdateChecker.parseVersionCode("1.22 beta") >
                UpdateChecker.parseVersionCode("1.22 alpha 2")
        )
        assertTrue(
            "同版本正式版必须大于 beta",
            UpdateChecker.parseVersionCode("1.22") >
                UpdateChecker.parseVersionCode("1.22 beta")
        )
        // 跨版本仍然按 x.y.z 主序比较，通道只决定同版本内的先后
        assertTrue(
            UpdateChecker.parseVersionCode("1.23 alpha") >
                UpdateChecker.parseVersionCode("1.22 beta")
        )
        // rc 留给正式版前最后一档
        assertEquals(1220098, UpdateChecker.parseVersionCode("1.22 rc 1"))
    }

    @Test
    fun `display notes strips sha line for announcement`() {
        // 更新公告按 Release 正文展示，但校验用的 SHA-256 行不该露给用户
        val notes = "相对上一版本改了什么\n\n- 修复小部件\n- 重写检查更新\n\nSHA-256: " +
            "3019ec60aabbccddeeff0011223344556677889900aabbccddeeff0011223344"
        val out = UpdateChecker.displayNotes(notes)
        assertFalse(out.contains("SHA-256"))
        assertFalse(out.contains("3019ec60"))
        assertTrue(out.contains("修复小部件"))
        assertTrue(out.contains("重写检查更新"))
        // 无 hash 的普通行原样保留
        assertEquals("普通说明", UpdateChecker.displayNotes("普通说明"))
        assertEquals("", UpdateChecker.displayNotes("   "))
    }

    @Test
    fun `has update compares codes correctly`() {
        assertTrue(UpdateChecker.hasUpdate(11400, 11300))
        assertFalse(UpdateChecker.hasUpdate(11300, 11300))
        assertFalse(UpdateChecker.hasUpdate(11200, 11300))
        assertFalse(UpdateChecker.hasUpdate(-1, 11300))
    }

    @Test
    fun `parse github release json`() {
        val json = """{"tag_name":"v1.14.0","body":"修复若干问题","assets":[{"name":"app.apk","browser_download_url":"https://github.com/u/r/releases/download/v1.14.0/app.apk"}]}"""
        val r = UpdateChecker.parseRelease(json)
        assertNotNull(r)
        assertEquals("v1.14.0", r!!.tagName)
        assertEquals(1140099, r.versionCode)
        assertEquals("https://github.com/u/r/releases/download/v1.14.0/app.apk", r.apkUrl)
        assertEquals("修复若干问题", r.notes)
    }

    @Test
    fun `parse release without apk returns empty url`() {
        val json = """{"tag_name":"v1.15.0","assets":[{"name":"src.zip","browser_download_url":"https://x/src.zip"}]}"""
        val r = UpdateChecker.parseRelease(json)
        assertNotNull(r)
        assertEquals("", r!!.apkUrl)
    }

    @Test
    fun `parse malformed json returns null`() {
        assertNull(UpdateChecker.parseRelease("{}"))
        assertNull(UpdateChecker.parseRelease("not json"))
    }

    @Test
    fun `escaped characters in notes are decoded`() {
        val json = """{"tag_name":"v1.14.0","body":"line1\nline2","assets":[]}"""
        val r = UpdateChecker.parseRelease(json)
        assertNotNull(r)
        assertTrue(r!!.notes.contains("\n"))
    }

    @Test
    fun `api url built correctly`() {
        assertEquals("https://api.github.com/repos/user/repo/releases?per_page=20", UpdateChecker.apiUrl("user/repo"))
        assertEquals("https://api.github.com/repos/user/repo/releases?per_page=20", UpdateChecker.apiUrl("/user/repo/"))
    }

    @Test
    fun `pickBest includes prerelease betas`() {
        // 真实场景：beta 是预发布，/releases/latest 不会返回，列表接口里才看得到
        val json = """
            [
              {"tag_name":"v1.14.0","prerelease":false,"body":"正式版","assets":[
                {"name":"app-release-v1.14.0.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.14.0/app-release-v1.14.0.apk"}]},
              {"tag_name":"v1.16.0-beta2","prerelease":true,"body":"测试版","assets":[
                {"name":"app-release-v1.16.0-beta2.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.16.0-beta2/app-release-v1.16.0-beta2.apk"}]}
            ]
        """.trimIndent()
        val r = UpdateChecker.pickBest(json)
        assertNotNull(r)
        assertEquals("v1.16.0-beta2", r!!.tagName)
        assertTrue("应取最高版本而不是最新发布", r.versionCode > UpdateChecker.parseVersionCode("v1.14.0"))
        assertTrue(r.apkUrl.endsWith("app-release-v1.16.0-beta2.apk"))
    }

    @Test
    fun `pickBest never hands an alpha build to regular users`() {
        // 真实泄漏场景：1.23-alpha1 的基线(12300)比 1.22-beta2(12200)高，
        // parseVersionCode 把 alpha 压到 0 档也救不回来（1230000 > 1220002）。
        // 只靠 suffix 分档是不够的，必须显式排除 alpha。
        val json = """
            [
              {"tag_name":"v1.22-beta2","prerelease":true,"body":"beta","assets":[
                {"browser_download_url":"https://github.com/o/r/releases/download/v1.22-beta2/a.apk"}]},
              {"tag_name":"v1.23-alpha1","prerelease":true,"body":"alpha","assets":[
                {"browser_download_url":"https://github.com/o/r/releases/download/v1.23-alpha1/a.apk"}]}
            ]
        """.trimIndent()
        val r = UpdateChecker.pickBest(json)
        assertNotNull(r)
        assertEquals("普通用户只能拿到 beta", "v1.22-beta2", r!!.tagName)
        // 开发者通道开着时才允许 alpha 参与合流，且只有基线更高才赢
        assertEquals("通道打开后挑到基线更高的 alpha", "v1.23-alpha1", UpdateChecker.pickBestAny(json)!!.tagName)
    }

    @Test
    fun `pickBest still works when only alpha exists`() {
        // 排除 alpha 后不能把 null 当成"无更新"的理由掩盖配置错误——
        // 只有 alpha 时普通通道就是没有可更新版本，返回 null 是对的。
        val json = """
            [
              {"tag_name":"v1.23-alpha1","body":"alpha","assets":[
                {"browser_download_url":"https://github.com/o/r/releases/download/v1.23-alpha1/a.apk"}]}
            ]
        """.trimIndent()
        assertNull(UpdateChecker.pickBest(json))
        assertNotNull(UpdateChecker.pickBestAny(json))
    }

    @Test
    fun `pickBest skips releases without apk asset`() {
        val json = """
            [
              {"tag_name":"v1.20.0","body":"没有附件","assets":[]},
              {"tag_name":"v1.16.0-beta1","body":"有附件","assets":[
                {"browser_download_url":"https://github.com/o/r/releases/download/v1.16.0-beta1/a.apk"}]}
            ]
        """.trimIndent()
        val r = UpdateChecker.pickBest(json)
        assertEquals("v1.16.0-beta1", r!!.tagName)
    }

    @Test
    fun `pickBest handles braces inside release notes`() {
        val json = """
            [
              {"tag_name":"v1.15.0","body":"说明里带 } 和 { 以及 \"引号\"","assets":[
                {"browser_download_url":"https://github.com/o/r/releases/download/v1.15.0/a.apk"}]}
            ]
        """.trimIndent()
        val r = UpdateChecker.pickBest(json)
        assertNotNull(r)
        assertEquals("v1.15.0", r!!.tagName)
    }

    @Test
    fun `pickBest returns null for empty list`() {
        assertEquals(null, UpdateChecker.pickBest("[]"))
    }

    // ---------------- 开发者测试通道（alpha）----------------

    @Test
    fun `alpha sequence parsing`() {
        assertEquals(3, UpdateChecker.alphaSeq("v1.22-alpha3"))
        assertEquals(3, UpdateChecker.alphaSeq("1.22 alpha 3"))
        assertEquals(2, UpdateChecker.alphaSeq("v1.22_alpha_2"))
        // 不带序号时按 1 处理，避免整条 tag 被当成 -1 漏掉
        assertEquals(1, UpdateChecker.alphaSeq("v1.22-alpha"))
        assertEquals(-1, UpdateChecker.alphaSeq("v1.22-beta"))
        assertEquals(-1, UpdateChecker.alphaSeq("v1.22"))
    }

    @Test
    fun `pickBestAny merges channels with stable over beta over alpha`() {
        val sameBase = """
            [
              {"tag_name":"v1.22","body":"正式","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.22/a.apk"}]},
              {"tag_name":"v1.22-beta","body":"beta","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.22-beta/a.apk"}]},
              {"tag_name":"v1.22-alpha2","body":"a2","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.22-alpha2/a.apk"}]},
              {"tag_name":"v1.22-alpha3","body":"a3","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.22-alpha3/a.apk"}]}
            ]
        """.trimIndent()
        // 同基线：正式版 > beta > alpha，合流后也必须是正式版
        assertEquals("v1.22", UpdateChecker.pickBestAny(sameBase)!!.tagName)
        // 普通通道结果一致（alpha 被排除，剩下的最高本来就是正式版）
        assertEquals("v1.22", UpdateChecker.pickBest(sameBase)!!.tagName)

        val newerAlpha = """
            [
              {"tag_name":"v1.22","body":"正式","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.22/a.apk"}]},
              {"tag_name":"v1.23-alpha1","body":"a","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.23-alpha1/a.apk"}]}
            ]
        """.trimIndent()
        // 基线更高时 alpha 才允许赢：自测新功能的常规操作
        assertEquals("v1.23-alpha1", UpdateChecker.pickBestAny(newerAlpha)!!.tagName)
        // 但普通用户永远拿不到它
        assertEquals("v1.22", UpdateChecker.pickBest(newerAlpha)!!.tagName)
    }

    @Test
    fun `pickBestAny ranks same base alpha by sequence`() {
        val json = """
            [
              {"tag_name":"v1.24-alpha2","body":"a2","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.24-alpha2/a.apk"}]},
              {"tag_name":"v1.24-alpha5","body":"a5","assets":[{"browser_download_url":"https://github.com/o/r/releases/download/v1.24-alpha5/a.apk"}]}
            ]
        """.trimIndent()
        // alpha 全被压到 0 档，versionCode 一样大，只能靠序号分先后
        assertEquals("v1.24-alpha5", UpdateChecker.pickBestAny(json)!!.tagName)
    }

    @Test
    fun `pickBestAny falls back to beta when no alpha exists`() {
        val json = """
            [{"tag_name":"v1.22-beta","body":"x","assets":[{"browser_download_url":"https://github.com/o/r/a.apk"}]}]
        """.trimIndent()
        assertEquals("v1.22-beta", UpdateChecker.pickBestAny(json)!!.tagName)
    }

    @Test
    fun `channel rank encodes stable over beta over alpha`() {
        val stable = UpdateChecker.channelRank("v1.22")
        val beta = UpdateChecker.channelRank("v1.22-beta")
        val beta2 = UpdateChecker.channelRank("v1.22-beta2")
        val alpha3 = UpdateChecker.channelRank("v1.22-alpha3")
        val alpha4 = UpdateChecker.channelRank("v1.22-alpha4")
        assertTrue("同基线 alpha3 < beta", alpha3 < beta)
        assertTrue("同基线 beta < 正式版", beta < stable)
        assertTrue("同基线 beta2 > beta", beta2 > beta)
        assertTrue("同基线 alpha4 > alpha3", alpha4 > alpha3)
        // 基线优先于档位：更高基线的 alpha 仍比低基线正式版新
        assertTrue(
            "1.23 alpha 比 1.22 正式版新",
            UpdateChecker.channelRank("v1.23-alpha1") > UpdateChecker.channelRank("v1.22")
        )
        assertEquals("解析不出来当 0", 0L, UpdateChecker.channelRank("nightly"))
    }

    @Test
    fun `dev channel never downgrades and never repeats the same build`() {
        val a3 = UpdateChecker.Release("v1.22-alpha3", 1220000, "u", "n")
        // 本地 alpha2：alpha3 更新
        assertTrue(UpdateChecker.isUpdateAvailable(a3, 1220000, "1.22 alpha 2"))
        // 本地已经是同一个包（写法不同：tag 带 v、"alpha3" vs "alpha 3"）：不提示
        assertFalse(UpdateChecker.isUpdateAvailable(a3, 1220000, "1.22 alpha 3"))
        // 本地 alpha4：不回退
        assertFalse(UpdateChecker.isUpdateAvailable(a3, 1220000, "1.22 alpha 4"))
        // 本地是 beta / 正式版：同基线 beta 已高于 alpha，不能拿更旧的 alpha 顶掉它
        assertFalse(UpdateChecker.isUpdateAvailable(a3, 1220001, "1.22 beta"))
        assertFalse(UpdateChecker.isUpdateAvailable(a3, 1220099, "1.22"))
        // 只有基线更高时才允许切到 alpha
        val newer = UpdateChecker.Release("v1.23-alpha1", 1230000, "u", "n")
        assertTrue(UpdateChecker.isUpdateAvailable(newer, 1220099, "1.22"))
    }

    @Test
    fun `dev channel picks up beta and stable over an installed alpha`() {
        // alpha 转正必须能收到：早前「只看 alpha」的实现会让人永远卡在自测包上
        val beta = UpdateChecker.Release("v1.22-beta", 1220001, "u", "n")
        assertTrue(UpdateChecker.isUpdateAvailable(beta, 1220000, "1.22 alpha 2"))
        val stable = UpdateChecker.Release("v1.22", 1220099, "u", "n")
        assertTrue(UpdateChecker.isUpdateAvailable(stable, 1220000, "1.22 alpha 2"))
        // 已是正式版就没得更新
        assertFalse(UpdateChecker.isUpdateAvailable(stable, 1220099, "1.22"))
    }
}
