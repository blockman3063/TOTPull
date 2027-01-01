package io.blockman.totpull.ui

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppLockSetupMode {
    ENABLE,
    CHANGE,
    DISABLE
}

private sealed class PinGateSubmitResult {
    data object Accepted : PinGateSubmitResult()
    data object Rejected : PinGateSubmitResult()
    data class LockedOut(val remainingMs: Long) : PinGateSubmitResult()
}

internal fun lockoutCountdownText(remainingMs: Long, locale: Locale = Locale.getDefault()): String {
    val seconds = ((remainingMs + 999L) / 1000L).toInt().coerceAtLeast(1)
    return if (locale.language.startsWith("zh")) {
        "尝试次数过多，请 ${seconds} 秒后再试"
    } else {
        "Too many attempts. Try again in ${seconds}s"
    }
}

object AppLockBiometrics {
    fun isAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 28) {
            // FingerprintManager may still report hardware on API 26–27, but
            // BiometricPrompt starts at API 28, so those devices unlock with PIN.
            fingerprintAvailable(context)
            return false
        }
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    val manager = context.getSystemService(BiometricManager::class.java)
                        ?: return false
                    manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                        BiometricManager.BIOMETRIC_SUCCESS
                }
                Build.VERSION.SDK_INT >= 29 -> {
                    val manager = context.getSystemService(BiometricManager::class.java)
                        ?: return false
                    @Suppress("DEPRECATION")
                    manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
                }
                else -> fingerprintAvailable(context)
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun prompt(
        activity: Activity,
        title: String,
        subtitle: String,
        negative: String,
        onSuccess: () -> Unit,
        onError: () -> Unit
    ) {
        promptBiometric(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negative = negative,
            biometricStrong = true,
            notifyOnUserCancel = false,
            singleTerminalCallback = false,
            onSuccess = onSuccess,
            onError = onError
        )
    }

    fun verifyToEnable(
        activity: Activity,
        title: String,
        subtitle: String,
        negative: String,
        onVerified: () -> Unit,
        onFailedOrCanceled: () -> Unit
    ) {
        if (!isAvailable(activity)) {
            onFailedOrCanceled()
            return
        }
        promptBiometric(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negative = negative,
            biometricStrong = true,
            notifyOnUserCancel = true,
            singleTerminalCallback = true,
            onSuccess = onVerified,
            onError = onFailedOrCanceled
        )
    }

    fun promptStrong(
        activity: Activity,
        title: String,
        subtitle: String,
        negative: String,
        onSuccess: () -> Unit,
        onError: () -> Unit
    ) {
        promptBiometric(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negative = negative,
            biometricStrong = true,
            notifyOnUserCancel = false,
            singleTerminalCallback = false,
            onSuccess = onSuccess,
            onError = onError
        )
    }

    private fun promptBiometric(
        activity: Activity,
        title: String,
        subtitle: String,
        negative: String,
        biometricStrong: Boolean,
        notifyOnUserCancel: Boolean,
        singleTerminalCallback: Boolean,
        onSuccess: () -> Unit,
        onError: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT < 28) {
            onError()
            return
        }
        val settled = AtomicBoolean(false)
        fun dispatchSuccess() {
            if (!singleTerminalCallback || settled.compareAndSet(false, true)) {
                onSuccess()
            }
        }
        fun dispatchError() {
            if (!singleTerminalCallback || settled.compareAndSet(false, true)) {
                onError()
            }
        }
        try {
            val executor = activity.mainExecutor
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton(negative, executor) { _, _ ->
                    if (notifyOnUserCancel) {
                        dispatchError()
                    }
                }
            if (biometricStrong && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
            val prompt = builder.build()
            prompt.authenticate(
                CancellationSignal(),
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult?
                    ) {
                        dispatchSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        val isCancel = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                            || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        if (!isCancel || notifyOnUserCancel) {
                            dispatchError()
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // In single-terminal verification flows, keep the system prompt open for retries.
                        if (!singleTerminalCallback) {
                            dispatchError()
                        }
                    }
                }
            )
        } catch (_: Throwable) {
            dispatchError()
        }
    }

    /**
     * compileSdk 37 no longer ships FingerprintManager stubs, so API 26–27 talks
     * to the platform class by name and falls back to PIN when that fails.
     */
    private fun fingerprintManager(context: Context): Any? {
        return try {
            context.getSystemService("fingerprint")
        } catch (_: Throwable) {
            null
        }
    }

    private fun fingerprintAvailable(context: Context): Boolean {
        val fingerprint = fingerprintManager(context) ?: return false
        return try {
            val hardware = fingerprint.javaClass.getMethod("isHardwareDetected")
                .invoke(fingerprint) as? Boolean ?: false
            val enrolled = fingerprint.javaClass.getMethod("hasEnrolledFingerprints")
                .invoke(fingerprint) as? Boolean ?: false
            hardware && enrolled
        } catch (_: Throwable) {
            false
        }
    }
}

internal fun enableAppLockBiometricWithVerification(context: Context) {
    val activity = context as? Activity
    if (activity == null) {
        Toast.makeText(
            context,
            context.getString(R.string.settings_app_lock_biometric_enable_failed),
            Toast.LENGTH_SHORT
        ).show()
        return
    }
    AppLockBiometrics.verifyToEnable(
        activity = activity,
        title = context.getString(R.string.settings_app_lock_biometric_enable_title),
        subtitle = context.getString(R.string.settings_app_lock_biometric_enable_subtitle),
        negative = context.getString(R.string.cancel),
        onVerified = {
            AppLockManager.setBiometric(context, true)
            UiBridge.setAppLockBiometric(AppPrefs.appLockBiometric(context))
        },
        onFailedOrCanceled = {
            Toast.makeText(
                context,
                context.getString(R.string.settings_app_lock_biometric_enable_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    )
}

@Composable
fun AppLockScreen(
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val biometricReady = AppLockManager.biometricEnabled(context)
            && AppLockBiometrics.isAvailable(context)
    val promptUnlockBiometric = {
        if (activity != null && AppLockManager.remainingLockoutMs(context) == 0L) {
            AppLockBiometrics.prompt(
                activity = activity,
                title = context.getString(R.string.app_lock_biometric_title),
                subtitle = context.getString(R.string.app_lock_biometric_subtitle),
                negative = context.getString(R.string.app_lock_use_pin),
                onSuccess = {
                    AppLockManager.clearLockout(context)
                    AppLockManager.unlock()
                    onUnlocked()
                },
                onError = { }
            )
        }
    }
    var autoPrompted by remember { mutableStateOf(false) }
    LaunchedEffect(biometricReady) {
        if (!biometricReady || activity == null || autoPrompted) {
            return@LaunchedEffect
        }
        if (AppLockManager.remainingLockoutMs(context) > 0L) {
            return@LaunchedEffect
        }
        autoPrompted = true
        delay(120L)
        promptUnlockBiometric()
    }
    PinGate(
        title = stringResource(R.string.app_lock_title),
        subtitle = stringResource(R.string.app_lock_subtitle),
        errorSubtitle = stringResource(R.string.app_lock_wrong_pin),
        confirmLabel = stringResource(R.string.app_lock_unlock),
        showBiometric = biometricReady,
        onBiometric = promptUnlockBiometric,
        lockoutEnabled = true,
        onSubmit = { pin ->
            val result = withContext(Dispatchers.Default) {
                AppLockManager.verifyPinWithLockout(context, pin)
            }
            when (result) {
                PinVerifyResult.Success -> {
                    AppLockManager.unlock()
                    onUnlocked()
                    PinGateSubmitResult.Accepted
                }
                is PinVerifyResult.WrongPin -> {
                    if (result.cooldownMs > 0L) {
                        PinGateSubmitResult.LockedOut(result.cooldownMs)
                    } else {
                        PinGateSubmitResult.Rejected
                    }
                }
                is PinVerifyResult.LockedOut -> PinGateSubmitResult.LockedOut(result.remainingMs)
            }
        }
    )
}

@Composable
fun AppLockReauthSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onAuthenticated: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val biometricReady = AppLockManager.biometricEnabled(context)
            && AppLockBiometrics.isAvailable(context)
    val promptReauthBiometric = {
        if (activity != null && AppLockManager.remainingLockoutMs(context) == 0L) {
            AppLockBiometrics.promptStrong(
                activity = activity,
                title = context.getString(R.string.app_lock_biometric_title),
                subtitle = context.getString(R.string.app_lock_biometric_subtitle),
                negative = context.getString(R.string.app_lock_use_pin),
                onSuccess = {
                    AppLockManager.clearLockout(context)
                    onAuthenticated()
                },
                onError = { }
            )
        }
    }
    var autoPrompted by remember { mutableStateOf(false) }
    LaunchedEffect(biometricReady) {
        if (!biometricReady || activity == null || autoPrompted) {
            return@LaunchedEffect
        }
        if (AppLockManager.remainingLockoutMs(context) > 0L) {
            return@LaunchedEffect
        }
        autoPrompted = true
        delay(120L)
        promptReauthBiometric()
    }
    PinGate(
        title = title,
        subtitle = subtitle,
        errorSubtitle = stringResource(R.string.app_lock_wrong_pin),
        confirmLabel = stringResource(R.string.app_lock_continue),
        showBiometric = biometricReady,
        compact = true,
        lockoutEnabled = true,
        onCancel = onDismiss,
        onBiometric = promptReauthBiometric,
        onSubmit = { pin ->
            val result = withContext(Dispatchers.Default) {
                AppLockManager.verifyPinWithLockout(context, pin)
            }
            when (result) {
                PinVerifyResult.Success -> {
                    onAuthenticated()
                    PinGateSubmitResult.Accepted
                }
                is PinVerifyResult.WrongPin -> {
                    if (result.cooldownMs > 0L) {
                        PinGateSubmitResult.LockedOut(result.cooldownMs)
                    } else {
                        PinGateSubmitResult.Rejected
                    }
                }
                is PinVerifyResult.LockedOut -> PinGateSubmitResult.LockedOut(result.remainingMs)
            }
        }
    )
}

@Composable
fun AppLockSetupSheet(
    mode: AppLockSetupMode,
    onDismiss: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    var step by remember(mode) { mutableIntStateOf(0) }
    var firstPin by remember(mode) { mutableStateOf("") }
    var error by remember(mode) { mutableStateOf<String?>(null) }

    val title = when (mode) {
        AppLockSetupMode.ENABLE -> when (step) {
            0 -> stringResource(R.string.app_lock_setup_title)
            else -> stringResource(R.string.app_lock_confirm_title)
        }
        AppLockSetupMode.CHANGE -> when (step) {
            0 -> stringResource(R.string.app_lock_enter_current)
            1 -> stringResource(R.string.app_lock_setup_title)
            else -> stringResource(R.string.app_lock_confirm_title)
        }
        AppLockSetupMode.DISABLE -> stringResource(R.string.app_lock_enter_current)
    }
    val subtitle = error ?: stringResource(R.string.app_lock_pin_hint)

    val lockoutEnabled = mode == AppLockSetupMode.DISABLE ||
        (mode == AppLockSetupMode.CHANGE && step == 0)

    PinGate(
        title = title,
        subtitle = subtitle,
        errorSubtitle = null,
        confirmLabel = stringResource(R.string.app_lock_continue),
        showBiometric = false,
        compact = true,
        lockoutEnabled = lockoutEnabled,
        onBiometric = {},
        onCancel = onDismiss,
        onSubmit = { pin ->
            error = null
            when (mode) {
                AppLockSetupMode.ENABLE -> {
                    if (step == 0) {
                        if (!AppLockCrypto.isValidPin(pin)) {
                            error = context.getString(R.string.app_lock_pin_invalid)
                            PinGateSubmitResult.Rejected
                        } else {
                            firstPin = pin
                            step = 1
                            PinGateSubmitResult.Accepted
                        }
                    } else if (pin == firstPin) {
                        val enabled = withContext(Dispatchers.Default) {
                            AppLockManager.enableWithPin(context, pin)
                        }
                        if (enabled) {
                            if (AppLockBiometricPromptPolicy.shouldOfferAfterPinSetup(
                                    mode = mode,
                                    biometricAvailable = AppLockBiometrics.isAvailable(context),
                                    biometricAlreadyEnabled = AppLockManager.biometricEnabled(context)
                                )
                            ) {
                                UiBridge.requestBiometricEnablePrompt()
                            }
                            onFinished()
                            PinGateSubmitResult.Accepted
                        } else {
                            error = context.getString(R.string.app_lock_pin_invalid)
                            PinGateSubmitResult.Rejected
                        }
                    } else {
                        error = context.getString(R.string.app_lock_pin_mismatch)
                        step = 0
                        firstPin = ""
                        PinGateSubmitResult.Rejected
                    }
                }
                AppLockSetupMode.CHANGE -> {
                    when (step) {
                        0 -> {
                            val verify = withContext(Dispatchers.Default) {
                                AppLockManager.verifyPinWithLockout(context, pin)
                            }
                            when (verify) {
                                PinVerifyResult.Success -> {
                                    step = 1
                                    PinGateSubmitResult.Accepted
                                }
                                is PinVerifyResult.WrongPin -> {
                                    if (verify.cooldownMs > 0L) {
                                        PinGateSubmitResult.LockedOut(verify.cooldownMs)
                                    } else {
                                        error = context.getString(R.string.app_lock_wrong_pin)
                                        PinGateSubmitResult.Rejected
                                    }
                                }
                                is PinVerifyResult.LockedOut ->
                                    PinGateSubmitResult.LockedOut(verify.remainingMs)
                            }
                        }
                        1 -> {
                            if (!AppLockCrypto.isValidPin(pin)) {
                                error = context.getString(R.string.app_lock_pin_invalid)
                                PinGateSubmitResult.Rejected
                            } else {
                                firstPin = pin
                                step = 2
                                PinGateSubmitResult.Accepted
                            }
                        }
                        else -> {
                            if (pin == firstPin) {
                                val updated = withContext(Dispatchers.Default) {
                                    AppLockManager.setPin(context, pin)
                                }
                                if (updated) {
                                    onFinished()
                                    PinGateSubmitResult.Accepted
                                } else {
                                    error = context.getString(R.string.app_lock_pin_invalid)
                                    step = 1
                                    firstPin = ""
                                    PinGateSubmitResult.Rejected
                                }
                            } else {
                                error = context.getString(R.string.app_lock_pin_mismatch)
                                step = 1
                                firstPin = ""
                                PinGateSubmitResult.Rejected
                            }
                        }
                    }
                }
                AppLockSetupMode.DISABLE -> {
                    val verify = withContext(Dispatchers.Default) {
                        AppLockManager.verifyPinWithLockout(context, pin)
                    }
                    when (verify) {
                        PinVerifyResult.Success -> {
                            AppLockManager.disable(context)
                            onFinished()
                            PinGateSubmitResult.Accepted
                        }
                        is PinVerifyResult.WrongPin -> {
                            if (verify.cooldownMs > 0L) {
                                PinGateSubmitResult.LockedOut(verify.cooldownMs)
                            } else {
                                error = context.getString(R.string.app_lock_wrong_pin)
                                PinGateSubmitResult.Rejected
                            }
                        }
                        is PinVerifyResult.LockedOut ->
                            PinGateSubmitResult.LockedOut(verify.remainingMs)
                    }
                }
            }
        }
    )
}

@Composable
private fun PinGate(
    title: String,
    subtitle: String,
    errorSubtitle: String?,
    confirmLabel: String?,
    showBiometric: Boolean,
    onBiometric: () -> Unit,
    onSubmit: suspend (String) -> PinGateSubmitResult,
    compact: Boolean = false,
    lockoutEnabled: Boolean = false,
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = FlTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var shakeKey by remember { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }
    var localError by remember { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var remainingLockoutMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lockoutEnabled) {
        remainingLockoutMs = if (lockoutEnabled) {
            AppLockManager.remainingLockoutMs(context)
        } else {
            0L
        }
    }

    val lockoutActive = lockoutEnabled && remainingLockoutMs > 0L

    LaunchedEffect(lockoutEnabled, lockoutActive) {
        if (!lockoutEnabled || !lockoutActive) {
            return@LaunchedEffect
        }
        while (true) {
            delay(1_000L)
            val updated = AppLockManager.remainingLockoutMs(context)
            remainingLockoutMs = updated
            if (updated <= 0L) {
                localError = false
                break
            }
        }
    }

    val inputEnabled = !verifying && !lockoutActive

    LaunchedEffect(shakeKey) {
        if (shakeKey == 0) {
            return@LaunchedEffect
        }
        shake.snapTo(0f)
        shake.animateTo(
            targetValue = 0f,
            animationSpec = keyframes {
                durationMillis = 360
                0f at 0
                -18f at 60
                16f at 120
                -12f at 180
                8f at 240
                0f at 360
            }
        )
    }

    fun haptic() {
        if (UiBridge.hapticFeedback.value) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun fail() {
        localError = true
        pin = ""
        shakeKey++
        if (UiBridge.hapticFeedback.value) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun trySubmit(candidate: String, force: Boolean) {
        if (!inputEnabled) {
            return
        }
        if (!force && candidate.length < AppLockCrypto.MAX_PIN_LENGTH) {
            return
        }
        if (candidate.length < AppLockCrypto.MIN_PIN_LENGTH) {
            return
        }
        verifying = true
        scope.launch {
            val result = try {
                onSubmit(candidate)
            } finally {
                verifying = false
            }
            when (result) {
                PinGateSubmitResult.Accepted -> {
                    pin = ""
                    localError = false
                }
                PinGateSubmitResult.Rejected -> fail()
                is PinGateSubmitResult.LockedOut -> {
                    remainingLockoutMs = result.remainingMs
                    fail()
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .then(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
            .background(if (compact) colors.sheet else colors.page)
            .then(if (compact) Modifier else Modifier.statusBarsPadding())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = if (compact) 8.dp else 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!compact) {
            Spacer(Modifier.height(36.dp))
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(colors.primary),
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
        }
        BasicText(
            text = title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = if (compact) 19.sp else 24.sp,
                lineHeight = if (compact) 24.sp else 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(8.dp))
        val subtitleText = when {
            lockoutActive -> lockoutCountdownText(remainingLockoutMs)
            localError && errorSubtitle != null -> errorSubtitle
            else -> subtitle
        }
        BasicText(
            text = subtitleText,
            style = TextStyle(
                color = if (localError || lockoutActive) colors.danger else colors.onSurfaceSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                letterSpacing = 0.sp
            )
        )
        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier.graphicsLayer { translationX = shake.value },
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val dots = AppLockCrypto.MAX_PIN_LENGTH
            for (i in 0 until dots) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            if (i < pin.length) colors.primary else colors.inset
                        )
                )
            }
        }
        Spacer(Modifier.height(28.dp))
        PinKeypad(
            enabled = inputEnabled,
            onDigit = { digit ->
                if (!inputEnabled || pin.length >= AppLockCrypto.MAX_PIN_LENGTH) {
                    return@PinKeypad
                }
                haptic()
                localError = false
                val next = pin + digit
                pin = next
                trySubmit(next, force = false)
            },
            onBackspace = {
                if (inputEnabled && pin.isNotEmpty()) {
                    haptic()
                    pin = pin.dropLast(1)
                    localError = false
                }
            },
            onBiometric = if (showBiometric) {
                {
                    haptic()
                    onBiometric()
                }
            } else {
                null
            }
        )
        if (confirmLabel != null) {
            Spacer(Modifier.height(16.dp))
            val enabled = inputEnabled && pin.length >= AppLockCrypto.MIN_PIN_LENGTH
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(if (enabled) colors.primary else colors.inset)
                    .clickable(enabled = enabled) {
                        haptic()
                        trySubmit(pin, force = true)
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    text = confirmLabel,
                    style = TextStyle(
                        color = if (enabled) colors.onPrimary else colors.onSurfaceTertiary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp
                    )
                )
            }
        }
        if (onCancel != null) {
            Spacer(Modifier.height(10.dp))
            BasicText(
                text = stringResource(R.string.cancel),
                style = TextStyle(
                    color = colors.onSurfaceSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.sp
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (!compact) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun PinKeypad(
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: (() -> Unit)?
) {
    val keys = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(if (onBiometric != null) "bio" else "", "0", "del")
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in keys) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (key in row) {
                    PinKey(
                        key = key,
                        enabled = enabled,
                        onDigit = onDigit,
                        onBackspace = onBackspace,
                        onBiometric = onBiometric
                    )
                }
            }
        }
    }
}

@Composable
private fun PinKey(
    key: String,
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: (() -> Unit)?
) {
    val colors = FlTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer { alpha = if (enabled || key.isEmpty()) 1f else 0.42f }
            .flElasticPress(enabled = enabled && key.isNotEmpty())
            .clip(CircleShape)
            .background(if (key.isEmpty()) colors.page.copy(alpha = 0f) else colors.card)
            .then(
                if (key.isEmpty()) {
                    Modifier
                } else {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null
                    ) {
                        when (key) {
                            "del" -> onBackspace()
                            "bio" -> onBiometric?.invoke()
                            else -> onDigit(key)
                        }
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        when (key) {
            "" -> Unit
            "del" -> Image(
                painter = painterResource(R.drawable.ic_backspace),
                contentDescription = stringResource(R.string.app_lock_backspace),
                colorFilter = ColorFilter.tint(colors.onSurface),
                modifier = Modifier.size(22.dp)
            )
            "bio" -> Image(
                painter = painterResource(R.drawable.ic_fingerprint),
                contentDescription = stringResource(R.string.app_lock_biometric_title),
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier.size(26.dp)
            )
            else -> BasicText(
                text = key,
                style = TextStyle(
                    color = colors.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.sp
                )
            )
        }
    }
}
