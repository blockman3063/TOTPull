package io.blockman.totpull.ui

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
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
import kotlinx.coroutines.launch

enum class AppLockSetupMode {
    ENABLE,
    CHANGE,
    DISABLE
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
            if (Build.VERSION.SDK_INT >= 29) {
                val manager = context.getSystemService(BiometricManager::class.java) ?: return false
                manager.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                fingerprintAvailable(context)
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
        if (Build.VERSION.SDK_INT >= 28) {
            promptBiometric(activity, title, subtitle, negative, onSuccess, onError)
        } else {
            onError()
        }
    }

    private fun promptBiometric(
        activity: Activity,
        title: String,
        subtitle: String,
        negative: String,
        onSuccess: () -> Unit,
        onError: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT < 28) {
            onError()
            return
        }
        try {
            val executor = activity.mainExecutor
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton(negative, executor) { _, _ -> }
                .build()
            prompt.authenticate(
                CancellationSignal(),
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult?
                    ) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                            && errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onError()
                        }
                    }

                    override fun onAuthenticationFailed() {
                        onError()
                    }
                }
            )
        } catch (_: Throwable) {
            onError()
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

@Composable
fun AppLockScreen(
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val biometricReady = AppLockManager.biometricEnabled(context)
            && AppLockBiometrics.isAvailable(context)
    PinGate(
        title = stringResource(R.string.app_lock_title),
        subtitle = stringResource(R.string.app_lock_subtitle),
        confirmLabel = stringResource(R.string.app_lock_unlock),
        showBiometric = biometricReady,
        onBiometric = {
            if (activity != null) {
                AppLockBiometrics.prompt(
                    activity = activity,
                    title = context.getString(R.string.app_lock_biometric_title),
                    subtitle = context.getString(R.string.app_lock_biometric_subtitle),
                    negative = context.getString(R.string.app_lock_use_pin),
                    onSuccess = {
                        AppLockManager.unlock()
                        onUnlocked()
                    },
                    onError = { }
                )
            }
        },
        onSubmit = { pin ->
            if (AppLockManager.verifyPin(context, pin)) {
                AppLockManager.unlock()
                onUnlocked()
                true
            } else {
                false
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

    PinGate(
        title = title,
        subtitle = subtitle,
        confirmLabel = stringResource(R.string.app_lock_continue),
        showBiometric = false,
        compact = true,
        onBiometric = {},
        onCancel = onDismiss,
        onSubmit = { pin ->
            error = null
            when (mode) {
                AppLockSetupMode.ENABLE -> {
                    if (step == 0) {
                        if (!AppLockCrypto.isValidPin(pin)) {
                            error = context.getString(R.string.app_lock_pin_invalid)
                            false
                        } else {
                            firstPin = pin
                            step = 1
                            true
                        }
                    } else if (pin == firstPin) {
                        if (AppLockManager.enableWithPin(context, pin)) {
                            onFinished()
                            true
                        } else {
                            error = context.getString(R.string.app_lock_pin_invalid)
                            false
                        }
                    } else {
                        error = context.getString(R.string.app_lock_pin_mismatch)
                        step = 0
                        firstPin = ""
                        false
                    }
                }
                AppLockSetupMode.CHANGE -> {
                    when (step) {
                        0 -> {
                            if (AppLockManager.verifyPin(context, pin)) {
                                step = 1
                                true
                            } else {
                                error = context.getString(R.string.app_lock_wrong_pin)
                                false
                            }
                        }
                        1 -> {
                            if (!AppLockCrypto.isValidPin(pin)) {
                                error = context.getString(R.string.app_lock_pin_invalid)
                                false
                            } else {
                                firstPin = pin
                                step = 2
                                true
                            }
                        }
                        else -> {
                            if (pin == firstPin && AppLockManager.setPin(context, pin)) {
                                onFinished()
                                true
                            } else {
                                error = context.getString(R.string.app_lock_pin_mismatch)
                                step = 1
                                firstPin = ""
                                false
                            }
                        }
                    }
                }
                AppLockSetupMode.DISABLE -> {
                    if (AppLockManager.verifyPin(context, pin)) {
                        AppLockManager.disable(context)
                        onFinished()
                        true
                    } else {
                        error = context.getString(R.string.app_lock_wrong_pin)
                        false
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
    confirmLabel: String?,
    showBiometric: Boolean,
    onBiometric: () -> Unit,
    onSubmit: (String) -> Boolean,
    compact: Boolean = false,
    onCancel: (() -> Unit)? = null
) {
    val colors = FlTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var shakeKey by remember { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }
    var localError by remember { mutableStateOf(false) }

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
        if (!force && candidate.length < AppLockCrypto.MAX_PIN_LENGTH) {
            return
        }
        if (candidate.length < AppLockCrypto.MIN_PIN_LENGTH) {
            return
        }
        if (onSubmit(candidate)) {
            pin = ""
            localError = false
        } else {
            fail()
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
        BasicText(
            text = if (localError && confirmLabel == null) {
                stringResource(R.string.app_lock_wrong_pin)
            } else {
                subtitle
            },
            style = TextStyle(
                color = if (localError) colors.danger else colors.onSurfaceSecondary,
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
            onDigit = { digit ->
                if (pin.length >= AppLockCrypto.MAX_PIN_LENGTH) {
                    return@PinKeypad
                }
                haptic()
                localError = false
                val next = pin + digit
                pin = next
                scope.launch {
                    trySubmit(next, force = false)
                }
            },
            onBackspace = {
                if (pin.isNotEmpty()) {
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
            val enabled = pin.length >= AppLockCrypto.MIN_PIN_LENGTH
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
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: (() -> Unit)?
) {
    val colors = FlTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(72.dp)
            .flElasticPress(enabled = key.isNotEmpty())
            .clip(CircleShape)
            .background(if (key.isEmpty()) colors.page.copy(alpha = 0f) else colors.card)
            .then(
                if (key.isEmpty()) {
                    Modifier
                } else {
                    Modifier.clickable(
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
