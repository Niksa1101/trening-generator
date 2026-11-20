package dev.trening.app.log

import android.util.Log
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

// JUnit 4 + Robolectric kroz vintage engine
@RunWith(RobolectricTestRunner::class)
class LogxTest {
    private val tag = "LogxTest"
    private val original = Logx.includeDetails

    @Before
    fun clear() {
        ShadowLog.clear()
    }

    @After
    fun restore() {
        Logx.includeDetails = original
    }

    @Test
    fun razvojnePorukeIduKrozLog() {
        Logx.v(tag, "v")
        Logx.d(tag, "d")
        Logx.i(tag, "i")
        val levels = ShadowLog.getLogsForTag(tag).map { it.type }
        assertEquals(listOf(Log.VERBOSE, Log.DEBUG, Log.INFO), levels)
    }

    @Test
    fun greskaURelaseUBezPorukeIzuzetka() {
        Logx.includeDetails = false
        Logx.e(tag, "db_open_failed", IllegalStateException("bol 7, beleska: lakat"))
        Logx.w(tag, "backup_failed")
        val logs = ShadowLog.getLogsForTag(tag)
        assertEquals("db_open_failed (IllegalStateException)", logs[0].msg)
        assertEquals(Log.ERROR, logs[0].type)
        assertEquals("backup_failed", logs[1].msg)
        assertEquals(Log.WARN, logs[1].type)
        assertTrue(logs.none { it.msg.contains("bol") || it.msg.contains("lakat") })
        assertTrue(logs.all { it.throwable == null })
    }

    @Test
    fun greskaUDebuguImaDetalje() {
        Logx.includeDetails = true
        Logx.e(tag, "parse_failed", IllegalArgumentException("los ulaz"))
        val msg = ShadowLog.getLogsForTag(tag).single().msg
        assertTrue(msg.startsWith("parse_failed: "))
        assertTrue(msg.contains("los ulaz"))
        assertFalse(msg.isBlank())
    }
}
