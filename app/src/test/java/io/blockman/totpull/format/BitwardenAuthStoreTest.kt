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

class BitwardenAuthStoreTest {

    @Test
    fun nonSqliteHeaderIsNotPlain() {
        val bad = File.createTempFile("bw-auth-bad", ".db")
        bad.deleteOnExit()
        bad.writeBytes(ByteArray(64) { 7 })
        assertFalse(BitwardenAuthStore.isPlainDatabaseFile(bad))
    }

    @Test
    fun fromValuesMapsTotpAndSteam() {
        val totp = BitwardenAuthStore.fromValues(
            BitwardenAuthStore.TYPE_TOTP, "Google", "alice", "JBSWY3DPEHPK3PXP",
            "SHA1", 6, 30, BitwardenAuthStore.PACKAGE, "Bitwarden Authenticator"
        )!!
        assertEquals(TotpEntry.TYPE_TOTP, totp.type)
        assertEquals("SHA1", totp.algorithm)

        val sha256 = BitwardenAuthStore.fromValues(
            BitwardenAuthStore.TYPE_TOTP, "Bank", "bob", "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            "SHA256", 8, 60, BitwardenAuthStore.PACKAGE, "Bitwarden Authenticator"
        )!!
        assertEquals("SHA256", sha256.algorithm)
        assertEquals(8, sha256.digits)

        val steam = BitwardenAuthStore.fromValues(
            BitwardenAuthStore.TYPE_STEAM, "Steam", "", "JBSWY3DPEHPK3PXP",
            "SHA1", 6, 30, BitwardenAuthStore.PACKAGE, "Bitwarden Authenticator"
        )!!
        assertEquals(TotpEntry.TYPE_STEAM, steam.type)
        assertEquals(5, steam.digits)

        assertNull(
            BitwardenAuthStore.fromValues(
                "HOTP", "x", "y", "JBSWY3DPEHPK3PXP",
                "SHA1", 6, 30, BitwardenAuthStore.PACKAGE, "Bitwarden Authenticator"
            )
        )
    }

    @Test
    fun shortBase32SecretAccepted() {
        val entry = BitwardenAuthStore.fromValues(
            BitwardenAuthStore.TYPE_TOTP, "I", "u", "JBSWY3DP",
            "SHA1", 6, 30, BitwardenAuthStore.PACKAGE, "Bitwarden Authenticator"
        )
        assertTrue(entry != null && entry.secret.length >= 8)
    }

    @Test
    fun deviceFixtureParses33EntriesWithoutSecretsInOutput() {
        val db = File("src/test/resources/bitwarden_auth/authenticator_database")
        assumeTrue("fixture db missing", db.isFile)
        assertTrue(BitwardenAuthStore.isPlainDatabaseFile(db))

        val entries = mutableListOf<TotpEntry>()
        DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { conn ->
            conn.createStatement().executeQuery(
                "SELECT type, issuer, accountName, key, algorithm, digits, period FROM items"
            ).use { rs ->
                while (rs.next()) {
                    val entry = BitwardenAuthStore.fromValues(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getInt(6),
                        rs.getInt(7),
                        BitwardenAuthStore.PACKAGE,
                        "Bitwarden Authenticator"
                    )
                    if (entry != null) {
                        entries.add(entry)
                    }
                }
            }
        }
        assertEquals(33, entries.size)
        assertEquals(32, entries.count { it.type == TotpEntry.TYPE_TOTP })
        assertEquals(1, entries.count { it.type == TotpEntry.TYPE_STEAM })
        assertTrue(entries.all { it.secret.length in 16..64 })
        assertTrue(entries.all { it.sourcePackage == BitwardenAuthStore.PACKAGE })
    }
}