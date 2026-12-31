package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditEntryValidationTest {
    @Test
    fun rejectsEmptySecret() {
        val state = EditEntryFormState(secret = "")
        val result = EditEntryValidation.validate(state)
        assertEquals(EditEntryValidationError.SecretRequired, result.fieldErrors[EditEntryField.SECRET])
    }

    @Test
    fun rejectsInvalidBase32Secret() {
        val state = EditEntryFormState(secret = "not-valid!!!")
        val result = EditEntryValidation.validate(state)
        assertEquals(EditEntryValidationError.SecretInvalid, result.fieldErrors[EditEntryField.SECRET])
    }

    @Test
    fun rejectsInvalidPeriodAndDigits() {
        val secret = TotpGenerator.normalizeSecret("JBSWY3DPEHPK3PXP")
        val state = EditEntryFormState(secret = secret, period = "5", digits = "4")
        val result = EditEntryValidation.validate(state)
        assertEquals(EditEntryValidationError.PeriodInvalid, result.fieldErrors[EditEntryField.PERIOD])
        assertEquals(EditEntryValidationError.DigitsInvalid, result.fieldErrors[EditEntryField.DIGITS])
    }

    @Test
    fun steamSkipsPeriodAndDigitValidation() {
        val secret = TotpGenerator.normalizeSecret("JBSWY3DPEHPK3PXP")
        val state = EditEntryFormState(
            secret = secret,
            type = EditEntryTypeOption.STEAM,
            period = "1",
            digits = "1"
        )
        val result = EditEntryValidation.validate(state)
        assertTrue(result.isValid)
    }

    @Test
    fun snapshotDetectsDirtyState() {
        val base = EditEntryFormState(name = "A")
        val snap = base.snapshot()
        assertEquals(snap, base.snapshot())
        assertFalse(base.copy(name = "B").snapshot() == snap)
    }

    @Test
    fun applyToEntryFillsIssuerFromNameWhenBlank() {
        val state = EditEntryFormState(
            name = "Account",
            issuer = "",
            secret = TotpGenerator.normalizeSecret("JBSWY3DPEHPK3PXP")
        )
        val entry = TotpEntry()
        EditEntryValidation.applyToEntry(state, entry)
        assertEquals("Account", entry.issuer)
        assertEquals("Account", entry.name)
    }

    @Test
    fun previewProducesCodeForValidTotp() {
        val secret = TotpGenerator.normalizeSecret("JBSWY3DPEHPK3PXP")
        val state = EditEntryFormState(secret = secret)
        val preview = EditEntryValidation.preview(state)
        assertNotNull(preview)
        assertFalse(preview!!.code.isBlank())
    }

    @Test
    fun previewReturnsNullForBadSecret() {
        assertNull(EditEntryValidation.preview(EditEntryFormState(secret = "bad")))
    }

    @Test
    fun applyToEntryPersistsIconKey() {
        val state = EditEntryFormState(
            name = "Account",
            secret = TotpGenerator.normalizeSecret("JBSWY3DPEHPK3PXP"),
            iconKey = "  SVG/github.svg  "
        )
        val entry = TotpEntry()
        EditEntryValidation.applyToEntry(state, entry)
        assertEquals("SVG/github.svg", entry.iconKey)

        val reset = state.copy(iconKey = "")
        EditEntryValidation.applyToEntry(reset, entry)
        assertEquals("", entry.iconKey)
    }
}