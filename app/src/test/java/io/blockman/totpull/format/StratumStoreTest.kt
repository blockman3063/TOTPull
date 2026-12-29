package io.blockman.totpull.format

import io.blockman.totpull.TotpEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager

class StratumStoreTest {

    @Test
    fun nonSqliteHeaderIsNotPlain() {
        val bad = File.createTempFile("stratum-bad", ".db3")
        bad.deleteOnExit()
        bad.writeBytes(ByteArray(64) { 7 })
        assertFalse(StratumStore.isPlainDatabaseFile(bad))
    }

    @Test
    fun fromValuesMapsTotpHotpSteamAndSkipsUnsupported() {
        val totp = StratumStore.fromValues(
            StratumStore.TYPE_TOTP, "Google", "alice", "JBSWY3DPEHPK3PXP",
            StratumStore.ALGO_SHA1, 6, 30, 0, "Web",
            StratumStore.PACKAGE, "Stratum"
        )!!
        assertEquals(TotpEntry.TYPE_TOTP, totp.type)
        assertEquals("Web", totp.group)

        val hotp = StratumStore.fromValues(
            StratumStore.TYPE_HOTP, "Bank", "bob", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            StratumStore.ALGO_SHA256, 8, 30, 7, "",
            StratumStore.PACKAGE, "Stratum"
        )!!
        assertEquals(TotpEntry.TYPE_HOTP, hotp.type)
        assertEquals("SHA256", hotp.algorithm)

        val steam = StratumStore.fromValues(
            StratumStore.TYPE_STEAM, "Steam", "gaben", "JBSWY3DPEHPK3PXP",
            StratumStore.ALGO_SHA1, 5, 30, 0, "",
            StratumStore.PACKAGE, "Stratum"
        )!!
        assertEquals(TotpEntry.TYPE_STEAM, steam.type)
        assertEquals(5, steam.digits)

        assertNull(
            StratumStore.fromValues(
                StratumStore.TYPE_MOBILE_OTP, "m", "u", "JBSWY3DPEHPK3PXP",
                StratumStore.ALGO_SHA1, 6, 30, 0, "",
                StratumStore.PACKAGE, "Stratum"
            )
        )
    }

    /** Parses a device-pulled vault via JDBC row walk (same rows as StratumStore on Android). */
    @Test
    fun deviceFixtureParses32TotpEntriesWithoutSecretsInOutput() {
        val path = System.getenv("STRATUM_FIXTURE_DB")
            ?: "C:\\Users\\Administrator\\AppData\\Local\\Temp\\stratum-inspect\\auth.db3"
        val db = File(path)
        assumeTrue("fixture db missing", db.isFile)
        assertTrue(StratumStore.isPlainDatabaseFile(db))

        val entries = mutableListOf<TotpEntry>()
        DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { conn ->
            conn.createStatement().executeQuery(
                "SELECT type, issuer, username, secret, algorithm, digits, period, counter " +
                    "FROM authenticator"
            ).use { rs ->
                while (rs.next()) {
                    val entry = StratumStore.fromValues(
                        rs.getInt(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getInt(5),
                        rs.getInt(6),
                        rs.getInt(7),
                        rs.getLong(8),
                        "",
                        StratumStore.PACKAGE,
                        "Stratum"
                    )
                    if (entry != null) {
                        entries.add(entry)
                    }
                }
            }
        }
        assertEquals(32, entries.size)
        assertEquals(32, entries.count { it.type == TotpEntry.TYPE_TOTP })
        assertEquals(1, entries.count { it.algorithm == "SHA256" })
        assertTrue(entries.all { it.secret.length in 16..64 })
        assertTrue(entries.all { it.sourcePackage == StratumStore.PACKAGE })
    }
}