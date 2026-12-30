package io.blockman.totpull

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilitiesSecurityTest {
    @Test
    fun primaryUserKeepsDataDataFallback() {
        assertArrayEquals(
            arrayOf("/data/user/0/", "/data/data/"),
            Capabilities.dataPrefixesForUid(10_394)
        )
        assertArrayEquals(
            arrayOf("/data/user/0/", "/data/data/"),
            Capabilities.dataPrefixesForUid(0)
        )
    }

    @Test
    fun workProfileUsesCurrentUserDataPrefix() {
        assertArrayEquals(
            arrayOf("/data/user/10/"),
            Capabilities.dataPrefixesForUid(10 * 100_000 + 10_394)
        )
        assertArrayEquals(
            arrayOf("/data/user/11/"),
            Capabilities.dataPrefixesForUid(11 * 100_000)
        )
    }

    @Test
    fun privateCopyCommandChownsAndChmods600Never666() {
        val cmd = Capabilities.privateCopyCommand(
            "/data/user/0/com.azure.authenticator/databases/PhoneFactor*",
            "/data/user/0/io.blockman.totpull/files/azure_tmp",
            10_394
        )
        assertTrue(cmd.contains("chmod 600"))
        assertTrue(cmd.contains("chmod 700"))
        assertTrue(cmd.contains("chown -R 10394:10394"))
        assertFalse(cmd.contains("chmod 666"))
        assertFalse(cmd.contains("666"))
    }

    @Test
    fun snapshotTtlAcceptsFreshJsonTimestamp() {
        val now = 1_700_000_000_000L
        val body = """{"v":1,"otpauth":"otpauth://totp/x?secret=AA","ts":${now - 60_000L}}"""
        assertTrue(Capabilities.snapshotFresh(body, 0L, now))
    }

    @Test
    fun snapshotTtlRejectsStaleJsonTimestamp() {
        val now = 1_700_000_000_000L
        val stale = now - Capabilities.SNAPSHOT_TTL_MS - 1L
        val body = """{"v":1,"entries":[],"ts":$stale}"""
        assertFalse(Capabilities.snapshotFresh(body, now, now))
    }

    @Test
    fun snapshotTtlFallsBackToFileMtimeWhenTsMissing() {
        val now = 1_700_000_000_000L
        val body = """{"v":1,"otpauth":"otpauth://totp/x?secret=AA"}"""
        assertTrue(Capabilities.snapshotFresh(body, now - 1_000L, now))
        assertFalse(
            Capabilities.snapshotFresh(body, now - Capabilities.SNAPSHOT_TTL_MS - 1L, now)
        )
        assertEquals(now - 1_000L, Capabilities.snapshotCreatedAt(body, now - 1_000L))
    }
}
