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
        assertEquals("https://api.github.com/repos/user/repo/releases/latest", UpdateChecker.apiUrl("user/repo"))
        assertEquals("https://api.github.com/repos/user/repo/releases/latest", UpdateChecker.apiUrl("/user/repo/"))
    }
}
