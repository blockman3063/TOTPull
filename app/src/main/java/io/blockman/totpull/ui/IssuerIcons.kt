package io.blockman.totpull.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.blockman.totpull.TotpEntry
import java.util.Locale

/**
 * Offline issuer badge registry. Matching is case-insensitive against issuer,
 * account name, and display name. Unknown issuers fall back to [IssuerBadgeFallback].
 */
internal object IssuerIcons {
    data class Spec(
        val id: String,
        val aliases: List<String>,
        val tint: Color,
        val monogram: String,
        val glyph: Glyph
    )

    enum class Glyph {
        MONOGRAM,
        GITHUB,
        GOOGLE,
        MICROSOFT,
        STEAM,
        APPLE,
        CLOUD,
        CHAT,
        SHIELD,
        PLAY,
        CONTROLLER
    }

    private val catalog: List<Spec> = listOf(
        spec("github", listOf("github"), Color(0xFF24292F), "GH", Glyph.GITHUB),
        spec("google", listOf("google", "gmail", "youtube"), Color(0xFF4285F4), "G", Glyph.GOOGLE),
        spec("microsoft", listOf("microsoft", "outlook", "xbox", "azure", "office"), Color(0xFF00A4EF), "MS", Glyph.MICROSOFT),
        spec("steam", listOf("steam"), Color(0xFF1B2838), "S", Glyph.STEAM),
        spec("riot", listOf("riot", "riot games", "league of legends", "valorant"), Color(0xFFD13639), "R", Glyph.CONTROLLER),
        spec("discord", listOf("discord"), Color(0xFF5865F2), "D", Glyph.CHAT),
        spec("bitwarden", listOf("bitwarden"), Color(0xFF175DDC), "BW", Glyph.SHIELD),
        spec("proton", listOf("proton", "protonmail", "proton mail"), Color(0xFF6D4AFF), "P", Glyph.SHIELD),
        spec("cloudflare", listOf("cloudflare"), Color(0xFFF38020), "CF", Glyph.CLOUD),
        spec("aws", listOf("aws", "amazon web services"), Color(0xFFFF9900), "AWS", Glyph.CLOUD),
        spec("gitlab", listOf("gitlab"), Color(0xFFFC6D26), "GL", Glyph.MONOGRAM),
        spec("apple", listOf("apple", "icloud"), Color(0xFF111111), "A", Glyph.APPLE),
        spec("amazon", listOf("amazon"), Color(0xFFFF9900), "a", Glyph.MONOGRAM),
        spec("twitter", listOf("twitter", "x.com", "x"), Color(0xFF111111), "X", Glyph.MONOGRAM),
        spec("reddit", listOf("reddit"), Color(0xFFFF4500), "r", Glyph.CHAT),
        spec("dropbox", listOf("dropbox"), Color(0xFF0061FF), "Db", Glyph.CLOUD),
        spec("slack", listOf("slack"), Color(0xFF4A154B), "Sl", Glyph.CHAT),
        spec("twitch", listOf("twitch"), Color(0xFF9146FF), "Tw", Glyph.PLAY),
        spec("paypal", listOf("paypal"), Color(0xFF003087), "PP", Glyph.MONOGRAM),
        spec("binance", listOf("binance"), Color(0xFFF3BA2F), "BN", Glyph.MONOGRAM),
        spec("coinbase", listOf("coinbase"), Color(0xFF0052FF), "CB", Glyph.MONOGRAM),
        spec("playstation", listOf("playstation", "sony"), Color(0xFF003791), "PS", Glyph.CONTROLLER),
        spec("nintendo", listOf("nintendo"), Color(0xFFE60012), "N", Glyph.CONTROLLER),
        spec("epic", listOf("epic games", "epicgames", "epic"), Color(0xFF313131), "E", Glyph.CONTROLLER),
        spec("ubisoft", listOf("ubisoft"), Color(0xFF000000), "U", Glyph.CONTROLLER),
        spec("telegram", listOf("telegram"), Color(0xFF229ED9), "T", Glyph.CHAT)
    )

    fun match(raw: String?): Spec? {
        val haystack = normalize(raw) ?: return null
        var best: Spec? = null
        var bestLen = 0
        for (spec in catalog) {
            for (alias in spec.aliases) {
                val needle = alias.trim().lowercase(Locale.ROOT)
                if (needle.isEmpty()) continue
                val hit = if (needle.length <= 2) haystack == needle else haystack == needle || haystack.contains(needle)
                if (hit) {
                    if (needle.length > bestLen) {
                        best = spec
                        bestLen = needle.length
                    }
                }
            }
        }
        return best
    }

    fun matchEntry(entry: TotpEntry): Spec? {
        return match(entry.issuer)
            ?: match(entry.displayName())
            ?: match(entry.name)
            ?: match(entry.sourceLabel)
    }

    fun catalogIds(): List<String> = catalog.map { it.id }

    private fun spec(
        id: String,
        aliases: List<String>,
        tint: Color,
        monogram: String,
        glyph: Glyph
    ) = Spec(id, aliases, tint, monogram, glyph)

    private fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw.trim().lowercase(Locale.ROOT)
    }
}

@Composable
internal fun IssuerBadge(entry: TotpEntry, dark: Boolean, modifier: Modifier = Modifier) {
    val spec = IssuerIcons.matchEntry(entry)
    if (spec == null) {
        IssuerBadgeFallback(entry = entry, dark = dark, modifier = modifier)
        return
    }
    val bg = if (dark) spec.tint.copy(alpha = 0.28f) else spec.tint.copy(alpha = 0.16f)
    val fg = if (dark) Color.White else spec.tint
    Box(
        modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        if (spec.glyph == IssuerIcons.Glyph.MONOGRAM) {
            BasicText(
                text = spec.monogram,
                style = TextStyle(
                    fontSize = if (spec.monogram.length > 2) 10.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = fg
                ),
                maxLines = 1
            )
        } else {
            Canvas(Modifier.size(22.dp)) {
                drawIssuerGlyph(spec.glyph, fg)
            }
        }
    }
}

@Composable
private fun IssuerBadgeFallback(entry: TotpEntry, dark: Boolean, modifier: Modifier = Modifier) {
    val label = entry.displayName()
    val seed = entry.issuer?.ifEmpty { entry.name } ?: label
    val hue = badgeHue(seed)
    val bgColor = if (dark) Color.hsl(hue, 0.40f, 0.24f) else Color.hsl(hue, 0.62f, 0.91f)
    val fgColor = if (dark) Color.hsl(hue, 0.78f, 0.76f) else Color.hsl(hue, 0.62f, 0.34f)
    Box(
        modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = badgeLetter(label),
            style = TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor
            ),
            maxLines = 1
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawIssuerGlyph(
    glyph: IssuerIcons.Glyph,
    color: Color
) {
    val stroke = Stroke(width = size.minDimension * 0.12f, cap = StrokeCap.Round)
    when (glyph) {
        IssuerIcons.Glyph.GITHUB -> {
            drawCircle(color, radius = size.minDimension * 0.38f, style = stroke)
            drawCircle(color, radius = size.minDimension * 0.08f, center = Offset(size.width * 0.38f, size.height * 0.42f))
            drawCircle(color, radius = size.minDimension * 0.08f, center = Offset(size.width * 0.62f, size.height * 0.42f))
        }
        IssuerIcons.Glyph.GOOGLE -> {
            drawArc(color, 40f, 280f, false, style = stroke)
            drawLine(color, Offset(size.width * 0.52f, size.height * 0.50f), Offset(size.width * 0.86f, size.height * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
        IssuerIcons.Glyph.MICROSOFT -> {
            val gap = size.minDimension * 0.08f
            val cell = (size.minDimension - gap) / 2f
            drawRect(color, Offset(0f, 0f), Size(cell, cell))
            drawRect(color, Offset(cell + gap, 0f), Size(cell, cell))
            drawRect(color, Offset(0f, cell + gap), Size(cell, cell))
            drawRect(color, Offset(cell + gap, cell + gap), Size(cell, cell))
        }
        IssuerIcons.Glyph.STEAM -> {
            drawCircle(color, radius = size.minDimension * 0.40f, style = stroke)
            drawCircle(color, radius = size.minDimension * 0.16f, center = Offset(size.width * 0.62f, size.height * 0.38f), style = stroke)
            drawLine(color, Offset(size.width * 0.28f, size.height * 0.70f), Offset(size.width * 0.52f, size.height * 0.48f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
        IssuerIcons.Glyph.APPLE -> {
            drawCircle(color, radius = size.minDimension * 0.28f, center = Offset(size.width * 0.50f, size.height * 0.58f))
            drawCircle(color, radius = size.minDimension * 0.10f, center = Offset(size.width * 0.62f, size.height * 0.22f))
        }
        IssuerIcons.Glyph.CLOUD -> {
            drawRoundRect(color, Offset(size.width * 0.12f, size.height * 0.42f), Size(size.width * 0.76f, size.height * 0.34f), CornerRadius(18f, 18f), style = stroke)
            drawCircle(color, radius = size.minDimension * 0.18f, center = Offset(size.width * 0.38f, size.height * 0.42f), style = stroke)
            drawCircle(color, radius = size.minDimension * 0.22f, center = Offset(size.width * 0.60f, size.height * 0.38f), style = stroke)
        }
        IssuerIcons.Glyph.CHAT -> {
            drawRoundRect(color, Offset(size.width * 0.12f, size.height * 0.16f), Size(size.width * 0.76f, size.height * 0.54f), CornerRadius(10f, 10f), style = stroke)
            val path = Path().apply {
                moveTo(size.width * 0.30f, size.height * 0.70f)
                lineTo(size.width * 0.24f, size.height * 0.88f)
                lineTo(size.width * 0.46f, size.height * 0.70f)
            }
            drawPath(path, color, style = stroke)
        }
        IssuerIcons.Glyph.SHIELD -> {
            val path = Path().apply {
                moveTo(size.width * 0.50f, size.height * 0.08f)
                lineTo(size.width * 0.86f, size.height * 0.24f)
                lineTo(size.width * 0.78f, size.height * 0.62f)
                lineTo(size.width * 0.50f, size.height * 0.92f)
                lineTo(size.width * 0.22f, size.height * 0.62f)
                lineTo(size.width * 0.14f, size.height * 0.24f)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        IssuerIcons.Glyph.PLAY -> {
            val path = Path().apply {
                moveTo(size.width * 0.32f, size.height * 0.18f)
                lineTo(size.width * 0.82f, size.height * 0.50f)
                lineTo(size.width * 0.32f, size.height * 0.82f)
                close()
            }
            drawPath(path, color)
        }
        IssuerIcons.Glyph.CONTROLLER -> {
            drawRoundRect(color, Offset(size.width * 0.08f, size.height * 0.32f), Size(size.width * 0.84f, size.height * 0.40f), CornerRadius(16f, 16f), style = stroke)
            drawCircle(color, radius = size.minDimension * 0.07f, center = Offset(size.width * 0.32f, size.height * 0.52f))
            drawCircle(color, radius = size.minDimension * 0.07f, center = Offset(size.width * 0.68f, size.height * 0.52f))
        }
        IssuerIcons.Glyph.MONOGRAM -> Unit
    }
}

internal fun badgeLetter(label: String): String {
    val trimmed = label.trim()
    if (trimmed.isEmpty()) return "?"
    val count = Character.charCount(trimmed.codePointAt(0))
    return trimmed.substring(0, count).uppercase(Locale.ROOT)
}

internal fun badgeHue(seed: String?): Float {
    val key = seed?.lowercase(Locale.ROOT).orEmpty().ifEmpty { "?" }
    return ((key.hashCode().toLong() and 0x7fffffffL) % 360L).toFloat()
}
