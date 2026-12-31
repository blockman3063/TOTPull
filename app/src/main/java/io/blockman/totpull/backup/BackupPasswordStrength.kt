package io.blockman.totpull.backup

/**
 * Pure passphrase strength scoring for newly created backup passwords.
 * JVM unit tests can call [evaluate] without Android dependencies.
 */
object BackupPasswordStrength {

    enum class Level {
        EMPTY,
        WEAK,
        FAIR,
        STRONG,
    }

    /**
     * Scores [password] from length (>= 8 / >= 12) and character classes
     * (lowercase, uppercase, digit, symbol).
     *
     * - [Level.EMPTY]: no characters
     * - [Level.STRONG]: length >= 12 with at least 3 classes, or length >= 8 with all 4 classes
     * - [Level.FAIR]: length >= 8 with at least 2 classes
     * - [Level.WEAK]: everything else
     */
    fun evaluate(password: CharSequence): Level {
        if (password.isEmpty()) {
            return Level.EMPTY
        }
        var hasLower = false
        var hasUpper = false
        var hasDigit = false
        var hasSymbol = false
        for (ch in password) {
            when {
                ch.isLowerCase() -> hasLower = true
                ch.isUpperCase() -> hasUpper = true
                ch.isDigit() -> hasDigit = true
                else -> hasSymbol = true
            }
        }
        var classes = 0
        if (hasLower) classes++
        if (hasUpper) classes++
        if (hasDigit) classes++
        if (hasSymbol) classes++
        val length = password.length
        return when {
            (length >= 12 && classes >= 3) || (length >= 8 && classes >= 4) -> Level.STRONG
            length >= 8 && classes >= 2 -> Level.FAIR
            else -> Level.WEAK
        }
    }
}
