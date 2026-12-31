package io.blockman.totpull.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.R
import kotlinx.coroutines.launch

private data class OnboardingPageCopy(
    val title: String,
    val body: String
)

private data class OnboardingPageSpec(
    @DrawableRes val iconRes: Int,
    val en: OnboardingPageCopy,
    val zh: OnboardingPageCopy
) {
    fun copy(isZh: Boolean): OnboardingPageCopy = if (isZh) zh else en
}

private val onboardingPages = listOf(
    OnboardingPageSpec(
        iconRes = R.drawable.ic_nav_codes,
        en = OnboardingPageCopy(
            title = "Offline vault & multi-app extraction",
            body = "TOTPull stores your codes in a local AndroidKeyStore-encrypted vault. " +
                "Import from authenticator apps via Xposed hooks, root access, backup files, or QR scan."
        ),
        zh = OnboardingPageCopy(
            title = "离线保险库与多应用提取",
            body = "TOTPull 使用 AndroidKeyStore 在本地加密保存验证码。" +
                "可通过 Xposed 注入、Root、备份文件或二维码扫描，从各类验证器应用导入。"
        )
    ),
    OnboardingPageSpec(
        iconRes = R.drawable.ic_export,
        en = OnboardingPageCopy(
            title = "Encrypted backup & restore points",
            body = "Automatic local encrypted .totpull backups land in a default folder. " +
                "One tap rolls back to a saved restore point when you need it."
        ),
        zh = OnboardingPageCopy(
            title = "加密备份与还原点",
            body = "自动在默认目录生成本地加密 .totpull 备份。" +
                "需要时可一键恢复到已保存的还原点。"
        )
    ),
    OnboardingPageSpec(
        iconRes = R.drawable.ic_lock,
        en = OnboardingPageCopy(
            title = "Privacy & app lock",
            body = "Optional PIN with biometric-first unlock, brute-force cooldown, secure screen, " +
                "and automatic clipboard clearing keep codes off shoulder-surfers."
        ),
        zh = OnboardingPageCopy(
            title = "隐私与应用锁",
            body = "可选 PIN 并优先生物识别解锁，配合暴力破解冷却、安全屏幕与剪贴板自动清除，" +
                "降低旁观者窥视风险。"
        )
    )
)

@Composable
fun FirstLaunchOnboardingScreen(
    onComplete: () -> Unit,
    onStartImport: () -> Unit
) {
    val colors = FlTheme.colors
    val context = LocalContext.current
    val isZh = remember(context) {
        context.resources.configuration.locales[0].language == "zh"
    }
    val strings = remember(isZh) {
        FirstLaunchOnboardingStrings(
            skip = if (isZh) "跳过" else "Skip",
            next = if (isZh) "下一步" else "Next",
            startImporting = if (isZh) "开始导入" else "Start Importing",
            enterVault = if (isZh) "直接进入" else "Enter Vault"
        )
    }
    val pagerState = rememberPagerState(pageCount = { onboardingPages.size })
    val scope = rememberCoroutineScope()
    val pageIndex = pagerState.currentPage
    val onLastPage = pageIndex == onboardingPages.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.page)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OnboardingSkipPill(text = strings.skip, onClick = onComplete)
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            beyondViewportPageCount = 1
        ) { page ->
            OnboardingPageContent(
                spec = onboardingPages[page],
                isZh = isZh
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            OnboardingPageIndicators(
                pageCount = onboardingPages.size,
                currentPage = pageIndex,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(20.dp))
            if (onLastPage) {
                OnboardingPrimaryPill(
                    text = strings.startImporting,
                    onClick = onStartImport,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OnboardingSecondaryButton(
                    text = strings.enterVault,
                    onClick = onComplete,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                OnboardingPrimaryPill(
                    text = strings.next,
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage(pageIndex + 1)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private data class FirstLaunchOnboardingStrings(
    val skip: String,
    val next: String,
    val startImporting: String,
    val enterVault: String
)

@Composable
private fun OnboardingPageContent(spec: OnboardingPageSpec, isZh: Boolean) {
    val colors = FlTheme.colors
    val copy = spec.copy(isZh)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(spec.iconRes),
                contentDescription = null,
                modifier = Modifier.size(52.dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(colors.onPrimaryContainer)
            )
        }
        Spacer(Modifier.height(32.dp))
        BasicText(
            text = copy.title,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                lineHeight = 30.sp
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        BasicText(
            text = copy.body,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                lineHeight = 24.sp
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun OnboardingSkipPill(text: String, onClick: () -> Unit) {
    val colors = FlTheme.colors
    Box(
        modifier = Modifier
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.block)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onSurfaceSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun OnboardingPageIndicators(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(pageCount) { index ->
            val selected = index == currentPage
            val width by animateDpAsState(
                targetValue = if (selected) 24.dp else 8.dp,
                animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f),
                label = "onboardingDotWidth"
            )
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(width)
                    .clip(RoundedCornerShape(FlCorners.Pill))
                    .background(
                        if (selected) colors.primary else colors.inset
                    )
            )
        }
    }
}

@Composable
private fun OnboardingPrimaryPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    Box(
        modifier = modifier
            .height(48.dp)
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.primary)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}

@Composable
private fun OnboardingSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlTheme.colors
    Box(
        modifier = modifier
            .height(44.dp)
            .flElasticPress()
            .clip(RoundedCornerShape(FlCorners.Pill))
            .background(colors.block)
            .flPressSurface(shape = RoundedCornerShape(FlCorners.Pill))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(
                color = colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}