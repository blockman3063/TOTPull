package io.blockman.totpull.ui

import android.content.Context
import android.os.SystemClock
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted PBKDF2-HMAC-SHA256 PIN hashing. Plaintext PINs are never persisted.
 */
object AppLockCrypto {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8
    const val ITERATIONS = 120_000
    const val KEY_LENGTH_BITS = 256
    const val SALT_BYTES = 16

    fun isValidPin(pin: String?): Boolean {
        if (pin == null) {
            return false
        }
        if (pin.length < MIN_PIN_LENGTH || pin.length > MAX_PIN_LENGTH) {
            return false
        }
        for (ch in pin) {
            if (ch < '0' || ch > '9') {
                return false
            }
        }
        return true
    }

    fun generateSalt(random: SecureRandom = SecureRandom()): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        return salt
    }

    fun hashPin(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun hashesEqual(left: ByteArray, right: ByteArray): Boolean {
        if (left.size != right.size) {
            return false
        }
        var diff = 0
        for (i in left.indices) {
            diff = diff or (left[i].toInt() xor right[i].toInt())
        }
        return diff == 0
    }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decode(value: String?): ByteArray {
        if (value.isNullOrEmpty()) {
            return ByteArray(0)
        }
        return try {
            Base64.getDecoder().decode(value)
        } catch (_: IllegalArgumentException) {
            ByteArray(0)
        }
    }

    fun verifyPin(pin: String, saltB64: String?, hashB64: String?): Boolean {
        if (!isValidPin(pin) || saltB64.isNullOrEmpty() || hashB64.isNullOrEmpty()) {
            return false
        }
        val salt = decode(saltB64)
        val expected = decode(hashB64)
        if (salt.isEmpty() || expected.isEmpty()) {
            return false
        }
        return hashesEqual(hashPin(pin, salt), expected)
    }
}

/**
 * In-memory lock session. Timeout math uses elapsedRealtime so wall-clock changes
 * cannot skip or stretch the auto-lock window.
 */
class AppLockSession {
    var enabled: Boolean = false
    var hasPin: Boolean = false
    var timeoutMs: Long = AppPrefs.APP_LOCK_TIMEOUT_DEFAULT_MS
    var locked: Boolean = false
    var lastBackgroundAt: Long = 0L
    var suppressUntilElapsedMs: Long = 0L

    fun lockIfEnabled() {
        if (enabled && hasPin) {
            locked = true
        }
        suppressUntilElapsedMs = 0L
    }

    fun unlock() {
        locked = false
        lastBackgroundAt = 0L
        suppressUntilElapsedMs = 0L
    }

    fun recordBackground(nowElapsedMs: Long) {
        lastBackgroundAt = nowElapsedMs
    }

    /**
     * Keep the next background trip from locking until [windowMs] elapses.
     * Repeated calls extend the window; they never shorten an already later deadline.
     */
    fun suppressNextBackgroundLock(
        nowElapsedMs: Long,
        windowMs: Long = AppLockManager.DEFAULT_SUPPRESS_WINDOW_MS
    ) {
        suppressUntilElapsedMs = maxOf(suppressUntilElapsedMs, nowElapsedMs + windowMs.coerceAtLeast(0L))
    }

    fun clearBackgroundSuppression() {
        suppressUntilElapsedMs = 0L
    }

    /**
     * Immediate timeout is 0 ms, so any recorded background trip locks on resume.
     * A cold start that never recorded a background stays unlocked unless [locked]
     * was already set. An in-flight one-shot suppression can skip that lock once,
     * but never unlocks a vault that is already locked.
     */
    fun shouldLockOnResume(nowElapsedMs: Long): Boolean {
        if (!enabled || !hasPin) {
            return false
        }
        if (locked) {
            return true
        }
        if (lastBackgroundAt > 0L && suppressUntilElapsedMs > 0L && nowElapsedMs <= suppressUntilElapsedMs) {
            suppressUntilElapsedMs = 0L
            lastBackgroundAt = 0L
            return false
        }
        if (nowElapsedMs > suppressUntilElapsedMs) {
            suppressUntilElapsedMs = 0L
        }
        if (lastBackgroundAt <= 0L) {
            return false
        }
        val elapsed = nowElapsedMs - lastBackgroundAt
        return elapsed >= timeoutMs
    }
}

/**
 * Pure lockout thresholds for failed PIN attempts. Wall-clock persistence lives in [AppPrefs].
 */
object AppLockLockoutPolicy {
    const val MAX_LOCKOUT_MS = 300_000L

    fun cooldownForFailures(failedAttempts: Int): Long = when {
        failedAttempts < 5 -> 0L
        failedAttempts in 5..7 -> 30_000L
        failedAttempts in 8..9 -> 120_000L
        else -> 300_000L
    }

    fun remainingLockoutMs(lockoutUntilMs: Long, nowMs: Long): Long {
        if (lockoutUntilMs <= 0L || lockoutUntilMs <= nowMs) {
            return 0L
        }
        if (lockoutUntilMs - MAX_LOCKOUT_MS > nowMs) {
            return MAX_LOCKOUT_MS
        }
        return lockoutUntilMs - nowMs
    }
}

/**
 * Pure policy for deciding whether to offer biometric unlock right after PIN setup.
 */
object AppLockBiometricPromptPolicy {
    fun shouldOfferAfterPinSetup(
        mode: AppLockSetupMode,
        biometricAvailable: Boolean,
        biometricAlreadyEnabled: Boolean = false
    ): Boolean {
        return mode == AppLockSetupMode.ENABLE && biometricAvailable && !biometricAlreadyEnabled
    }
}

sealed class PinVerifyResult {
    data object Success : PinVerifyResult()
    data class WrongPin(val failedAttempts: Int, val cooldownMs: Long) : PinVerifyResult()
    data class LockedOut(val remainingMs: Long) : PinVerifyResult()
}

/**
 * Process-wide app lock: crypto, persisted settings, and resume/background policy.
 */
object AppLockManager {
    const val DEFAULT_SUPPRESS_WINDOW_MS = 180_000L

    val session = AppLockSession()

    @Volatile
    private var loaded = false

    @Volatile
    private var uiColdStartHandled = false

    private val verifyLock = Any()

    fun load(context: Context) {
        session.enabled = AppPrefs.appLockEnabled(context)
        session.hasPin = AppPrefs.appLockPinHash(context).isNotEmpty()
                && AppPrefs.appLockPinSalt(context).isNotEmpty()
        session.timeoutMs = AppPrefs.appLockTimeoutMs(context)
        loaded = true
        publish()
        UiBridge.setAppLockBiometric(AppPrefs.appLockBiometric(context) && session.enabled && session.hasPin)
    }

    fun ensureLoaded(context: Context) {
        if (!loaded) {
            load(context)
        }
    }

    fun isEnabled(context: Context): Boolean {
        ensureLoaded(context)
        return session.enabled && session.hasPin
    }

    fun isLocked(): Boolean = session.locked

    fun lock() {
        session.lockIfEnabled()
        publish()
    }

    fun unlock() {
        session.unlock()
        publish()
    }

    @JvmOverloads
    fun shouldRecordBackgroundOnStop(
        isChangingConfigurations: Boolean,
        recreatingForLocale: Boolean = false
    ): Boolean = !isChangingConfigurations && !recreatingForLocale

    fun recordBackground(nowElapsedMs: Long) {
        session.recordBackground(nowElapsedMs)
    }

    fun shouldLockOnResume(nowElapsedMs: Long): Boolean {
        return session.shouldLockOnResume(nowElapsedMs)
    }

    /**
     * Skip the next auto-lock caused by a short in-app background trip
     * (camera, picker, secondary activity, or Xposed target launch).
     */
    @JvmOverloads
    fun suppressNextBackgroundLock(windowMs: Long = DEFAULT_SUPPRESS_WINDOW_MS) {
        session.suppressNextBackgroundLock(SystemClock.elapsedRealtime(), windowMs)
    }

    /**
     * Drop any leftover one-shot background-lock suppression, for example when
     * [MainActivity] is genuinely finishing rather than recreating.
     */
    fun clearBackgroundSuppression() {
        session.clearBackgroundSuppression()
    }

    /**
     * First UI surface in this process locks the vault when App Lock is enabled,
     * including a cold deep-link into a secondary activity.
     */
    fun handleUiColdStart(context: Context) {
        ensureLoaded(context)
        synchronized(this) {
            if (!uiColdStartHandled) {
                if (session.enabled && session.hasPin) {
                    session.lockIfEnabled()
                }
                uiColdStartHandled = true
                publish()
            }
        }
    }

    fun setPin(context: Context, pin: String): Boolean {
        if (!AppLockCrypto.isValidPin(pin)) {
            return false
        }
        val salt = AppLockCrypto.generateSalt()
        val hash = AppLockCrypto.hashPin(pin, salt)
        AppPrefs.setAppLockPinSalt(context, AppLockCrypto.encode(salt))
        AppPrefs.setAppLockPinHash(context, AppLockCrypto.encode(hash))
        session.hasPin = true
        return true
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        ensureLoaded(context)
        return AppLockCrypto.verifyPin(
            pin,
            AppPrefs.appLockPinSalt(context),
            AppPrefs.appLockPinHash(context)
        )
    }

    fun failedAttempts(context: Context): Int {
        ensureLoaded(context)
        return AppPrefs.appLockFailedAttempts(context)
    }

    fun remainingLockoutMs(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        ensureLoaded(context)
        val lockoutUntilMs = AppPrefs.appLockLockoutUntilMs(context)
        if (lockoutUntilMs > 0L && lockoutUntilMs - AppLockLockoutPolicy.MAX_LOCKOUT_MS > nowMs) {
            val clampedUntil = nowMs + AppLockLockoutPolicy.MAX_LOCKOUT_MS
            AppPrefs.setAppLockLockoutUntilMs(context, clampedUntil)
            return AppLockLockoutPolicy.MAX_LOCKOUT_MS
        }
        return AppLockLockoutPolicy.remainingLockoutMs(lockoutUntilMs, nowMs)
    }

    fun verifyPinWithLockout(
        context: Context,
        pin: String,
        nowMs: Long = System.currentTimeMillis()
    ): PinVerifyResult = synchronized(verifyLock) {
        ensureLoaded(context)
        val remaining = remainingLockoutMs(context, nowMs)
        if (remaining > 0L) {
            return PinVerifyResult.LockedOut(remaining)
        }
        val ok = AppLockCrypto.verifyPin(
            pin,
            AppPrefs.appLockPinSalt(context),
            AppPrefs.appLockPinHash(context)
        )
        if (ok) {
            resetLockoutState(context)
            return PinVerifyResult.Success
        }
        val attempts = AppPrefs.appLockFailedAttempts(context) + 1
        AppPrefs.setAppLockFailedAttempts(context, attempts)
        val cooldown = AppLockLockoutPolicy.cooldownForFailures(attempts)
        AppPrefs.setAppLockLockoutUntilMs(context, if (cooldown > 0L) nowMs + cooldown else 0L)
        return PinVerifyResult.WrongPin(attempts, cooldown)
    }

    fun clearLockout(context: Context) {
        resetLockoutState(context)
    }

    private fun resetLockoutState(context: Context) {
        AppPrefs.setAppLockFailedAttempts(context, 0)
        AppPrefs.setAppLockLockoutUntilMs(context, 0L)
    }

    fun enableWithPin(context: Context, pin: String): Boolean {
        if (!setPin(context, pin)) {
            return false
        }
        AppPrefs.setAppLockEnabled(context, true)
        resetLockoutState(context)
        session.enabled = true
        session.hasPin = true
        unlock()
        return true
    }

    fun disable(context: Context) {
        AppPrefs.setAppLockEnabled(context, false)
        AppPrefs.setAppLockPinHash(context, "")
        AppPrefs.setAppLockPinSalt(context, "")
        AppPrefs.setAppLockBiometric(context, false)
        resetLockoutState(context)
        session.enabled = false
        session.hasPin = false
        UiBridge.setAppLockBiometric(false)
        unlock()
    }

    fun setBiometric(context: Context, enabled: Boolean) {
        val effective = enabled && isEnabled(context)
        AppPrefs.setAppLockBiometric(context, effective)
        UiBridge.setAppLockBiometric(effective)
        publish()
    }

    fun biometricEnabled(context: Context): Boolean {
        return isEnabled(context) && AppPrefs.appLockBiometric(context)
    }

    fun setTimeoutMs(context: Context, timeoutMs: Long) {
        AppPrefs.setAppLockTimeoutMs(context, timeoutMs)
        session.timeoutMs = AppPrefs.appLockTimeoutMs(context)
        publish()
    }

    fun timeoutMs(context: Context): Long {
        ensureLoaded(context)
        return session.timeoutMs
    }

    private fun publish() {
        UiBridge.setVaultLocked(session.locked)
        UiBridge.setAppLockEnabled(session.enabled && session.hasPin)
        UiBridge.setAppLockTimeoutMs(session.timeoutMs)
    }
}
