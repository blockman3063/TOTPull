package io.blockman.totpull.ui

import io.blockman.totpull.TotpEntry
import io.blockman.totpull.TotpGenerator

enum class EditEntryTypeOption(val storage: String, val label: String) {
    TOTP(TotpEntry.TYPE_TOTP, "TOTP"),
    HOTP(TotpEntry.TYPE_HOTP, "HOTP"),
    STEAM(TotpEntry.TYPE_STEAM, "Steam");

    companion object {
        fun fromStorage(type: String?): EditEntryTypeOption {
            return when (type) {
                TotpEntry.TYPE_HOTP -> HOTP
                TotpEntry.TYPE_STEAM -> STEAM
                else -> TOTP
            }
        }

        fun fromLabel(label: String): EditEntryTypeOption {
            return when (label.trim()) {
                HOTP.label -> HOTP
                STEAM.label -> STEAM
                else -> TOTP
            }
        }
    }
}

data class EditEntryFormState(
    val name: String = "",
    val issuer: String = "",
    val group: String = "",
    val note: String = "",
    val secret: String = "",
    val type: EditEntryTypeOption = EditEntryTypeOption.TOTP,
    val algorithm: String = "SHA1",
    val period: String = "30",
    val digits: String = "6",
    val counter: String = "0",
    val pin: String = "",
    val iconKey: String = "",
) {
    fun snapshot(): String {
        return listOf(
            name,
            issuer,
            group,
            note,
            secret,
            type.label,
            algorithm,
            period,
            digits,
            counter,
            pin,
            iconKey
        ).joinToString("\u0000")
    }

    companion object {
        fun fromEntry(entry: TotpEntry): EditEntryFormState {
            val type = EditEntryTypeOption.fromStorage(entry.type)
            return EditEntryFormState(
                name = entry.name.orEmpty(),
                issuer = entry.issuer.orEmpty(),
                group = entry.group.orEmpty(),
                note = entry.note.orEmpty(),
                secret = entry.secret.orEmpty(),
                type = type,
                algorithm = entry.getAlgorithmForMac(),
                period = entry.period.toString(),
                digits = entry.digits.toString(),
                counter = entry.counter.toString(),
                pin = entry.pin.orEmpty(),
                iconKey = entry.iconKey.orEmpty().trim()
            )
        }
    }
}

enum class EditEntryField {
    SECRET,
    PERIOD,
    DIGITS
}

data class EditEntryValidationResult(
    val fieldErrors: Map<EditEntryField, EditEntryValidationError> = emptyMap()
) {
    val isValid: Boolean get() = fieldErrors.isEmpty()
}

sealed class EditEntryValidationError {
    data object SecretRequired : EditEntryValidationError()
    data object SecretInvalid : EditEntryValidationError()
    data object PeriodInvalid : EditEntryValidationError()
    data object DigitsInvalid : EditEntryValidationError()
}

data class EditEntryPreview(
    val code: String,
    val subtitle: String
)

object EditEntryValidation {
    val algorithmOptions: List<Pair<String, String>> = listOf(
        "SHA1" to "SHA-1",
        "SHA256" to "SHA-256",
        "SHA512" to "SHA-512"
    )

    val digitOptions: List<Int> = listOf(5, 6, 7, 8)

    fun normalizeSecretInput(raw: String): String = TotpGenerator.normalizeSecret(raw.trim())

    fun validate(state: EditEntryFormState): EditEntryValidationResult {
        val errors = linkedMapOf<EditEntryField, EditEntryValidationError>()
        val secret = normalizeSecretInput(state.secret)
        if (secret.isEmpty()) {
            errors[EditEntryField.SECRET] = EditEntryValidationError.SecretRequired
        } else if (!TotpGenerator.isValidBase32(secret)) {
            errors[EditEntryField.SECRET] = EditEntryValidationError.SecretInvalid
        }

        val steam = state.type == EditEntryTypeOption.STEAM
        val hotp = state.type == EditEntryTypeOption.HOTP
        if (!hotp && !steam) {
            val period = parseStrictInt(state.period)
            if (period == null || period < 10 || period > 300) {
                errors[EditEntryField.PERIOD] = EditEntryValidationError.PeriodInvalid
            }
            val digits = parseStrictInt(state.digits)
            if (digits == null || digits < 5 || digits > 8) {
                errors[EditEntryField.DIGITS] = EditEntryValidationError.DigitsInvalid
            }
        }
        return EditEntryValidationResult(errors)
    }

    fun applyToEntry(state: EditEntryFormState, entry: TotpEntry): TotpEntry {
        val secret = normalizeSecretInput(state.secret)
        val type = state.type.storage
        var period = 30
        var digits = if (type == TotpEntry.TYPE_STEAM) 5 else 6
        if (type != TotpEntry.TYPE_HOTP && type != TotpEntry.TYPE_STEAM) {
            period = parseStrictInt(state.period) ?: 30
            digits = parseStrictInt(state.digits) ?: 6
        } else if (type == TotpEntry.TYPE_STEAM) {
            period = 30
            digits = 5
        }
        entry.secret = secret
        entry.type = type
        entry.name = state.name.trim()
        entry.issuer = state.issuer.trim()
        entry.group = state.group.trim()
        entry.note = state.note.trim()
        entry.algorithm = state.algorithm.ifEmpty { "SHA1" }
        entry.period = period
        entry.digits = digits
        entry.counter = parseLong(state.counter, 0L)
        entry.pin = state.pin.trim()
        entry.iconKey = state.iconKey.trim()
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name
        }
        return entry
    }

    fun effectiveTypeUi(state: EditEntryFormState): EditEntryFormState {
        return when (state.type) {
            EditEntryTypeOption.STEAM -> state.copy(
                algorithm = "SHA1",
                period = "30",
                digits = "5"
            )
            else -> state
        }
    }

    fun preview(state: EditEntryFormState): EditEntryPreview? {
        val working = effectiveTypeUi(state)
        val secret = normalizeSecretInput(working.secret)
        if (secret.isEmpty() || !TotpGenerator.isValidBase32(secret)) {
            return null
        }
        val type = working.type.storage
        val period = parseInt(working.period, 30)
        val digits = parseInt(working.digits, if (type == TotpEntry.TYPE_STEAM) 5 else 6)
        if (type != TotpEntry.TYPE_STEAM) {
            if (period < 10 || period > 300 || digits < 5 || digits > 8) {
                return null
            }
        }
        val temp = TotpEntry().apply {
            this.secret = secret
            this.type = type
            algorithm = working.algorithm.ifEmpty { "SHA1" }
            this.period = if (type == TotpEntry.TYPE_STEAM) 30 else period
            this.digits = if (type == TotpEntry.TYPE_STEAM) 5 else digits
            counter = parseLong(working.counter, 0L)
        }
        val code = TotpGenerator.generate(temp) ?: return null
        if (code.isEmpty()) {
            return null
        }
        val formatted = formatPreviewCode(code, type)
        val subtitle = if (TotpEntry.TYPE_HOTP == type) {
            "HOTP #${temp.counter}"
        } else {
            val remaining = period - ((System.currentTimeMillis() / 1000L) % period)
            "${remaining}s"
        }
        return EditEntryPreview(formatted, subtitle)
    }

    private fun formatPreviewCode(code: String, type: String): String {
        if (TotpEntry.TYPE_STEAM == type) {
            return code
        }
        return when (code.length) {
            6 -> code.substring(0, 3) + " " + code.substring(3)
            8 -> code.substring(0, 4) + " " + code.substring(4)
            else -> code
        }
    }

    fun parseStrictInt(value: String): Int? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            return null
        }
        return trimmed.toIntOrNull()
    }

    fun parseInt(value: String, fallback: Int): Int = parseStrictInt(value) ?: fallback

    fun parseLong(value: String, fallback: Long): Long {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            return fallback
        }
        return trimmed.toLongOrNull() ?: fallback
    }
}