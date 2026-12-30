package io.blockman.totpull

import io.blockman.totpull.extract.ExtractContext
import io.blockman.totpull.extract.ExtractDispatch
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HookExtractorDispatchTest {
    @Test
    fun moduleTargetsResolveToExtractors() {
        for (pkg in ScopeActionHelper.MODULE_TARGET_PACKAGES) {
            val extractor = ExtractDispatch.forPackage(pkg)
            assertNotNull("no extractor registered for $pkg", extractor)
            assertTrue(
                "extractor for $pkg rejected its own package",
                extractor!!.handlesPackage(pkg),
            )
        }
    }

    @Test
    fun extractDispatchCoversExactlyModuleTargets() {
        val covered = ExtractDispatch.all()
            .flatMap { ex ->
                ScopeActionHelper.MODULE_TARGET_PACKAGES.filter { ex.handlesPackage(it) }
            }
            .toSet()
        assertEquals(
            ScopeActionHelper.MODULE_TARGET_PACKAGES.toSet(),
            covered,
        )
    }

    @Test
    fun hasUriDetectsDuplicates() {
        val uris = JSONArray()
        uris.put("otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP")
        assertTrue(ExtractContext.hasUri(uris, "otpauth://totp/Test?secret=JBSWY3DPEHPK3PXP"))
        assertFalse(ExtractContext.hasUri(uris, "otpauth://totp/Other?secret=JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun mergeProbeUrisSkipsDuplicates() {
        val dest = JSONArray()
        dest.put("otpauth://totp/A?secret=JBSWY3DPEHPK3PXP")
        val more = JSONArray()
        more.put("otpauth://totp/A?secret=JBSWY3DPEHPK3PXP")
        more.put("otpauth://totp/B?secret=JBSWY3DPEHPK3PXP")
        ExtractContext.mergeProbeUris(dest, more)
        assertEquals(2, dest.length())
        assertTrue(ExtractContext.hasUri(dest, "otpauth://totp/B?secret=JBSWY3DPEHPK3PXP"))
    }
}