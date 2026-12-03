package com.lanmediabrowser.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.lanmediabrowser.data.model.ArtStyleMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val DefaultWatchRuby = Color(0xFFFF3B5C)

@Immutable
data class ArtThemeSpec(
    val mode: ArtStyleMode,
    val isLight: Boolean,
    val canvasBg: Color,
    val cardBg: Color,
    val elevatedBg: Color,
    val sheetBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val chromeFg: Color,
    val accentPrimary: Color,
    val onAccentPrimary: Color,
    val accentSecondary: Color,
    val watchFull: Color,
    val watchBase: Color,
    val watchDotDim: Color,
    val watchDotBright: Color,
    val glassTint: Color,
    val glassDefaultAlpha: Float,
    val rimColor: Color,
    val cornerScale: Float,
    val borderWeightScale: Float,
    val fontFamily: FontFamily
)

fun artThemeFor(mode: ArtStyleMode): ArtThemeSpec = when (mode) {
    // 0. 默认：黑曜晶环（100% 保留超薄高光泽液态玻璃 + 纯黑曜底 + 单点绯红）
    ArtStyleMode.OBSIDIAN_CRYSTAL -> ArtThemeSpec(
        mode = mode,
        isLight = false,
        canvasBg = Color(0xFF06070A),
        cardBg = Color(0xFF0E1016),
        elevatedBg = Color(0xFF171A23),
        sheetBg = Color(0xF5080A0F),
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = Color(0xBDEDF2F7),
        textMuted = Color(0x78CBD5E1),
        chromeFg = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFFF8FAFC),
        onAccentPrimary = Color(0xFF07090D),
        accentSecondary = Color(0xFFE2E8F0),
        watchFull = DefaultWatchRuby,
        watchBase = Color(0xFF1C2029),
        watchDotDim = Color(0xFF454D5E),
        watchDotBright = Color(0xFFFFFFFF),
        glassTint = Color(0xFF07090E),
        glassDefaultAlpha = 0.065f,
        rimColor = Color(0xFFFFFFFF),
        cornerScale = 1.0f,
        borderWeightScale = 1.0f,
        fontFamily = FontFamily.Default
    )

    // 1. 映白：昼光美术馆白瓷 + 清透水滴玻璃 + 深墨排版
    ArtStyleMode.RADIANT_WHITE -> ArtThemeSpec(
        mode = mode,
        isLight = true,
        canvasBg = Color(0xFFF4F6FA),
        cardBg = Color(0xFFFFFFFF),
        elevatedBg = Color(0xFFEAEEF5),
        sheetBg = Color(0xF7FAFBFD),
        textPrimary = Color(0xFF0B101B),
        textSecondary = Color(0xFF3E4859),
        textMuted = Color(0xFF748094),
        chromeFg = Color(0xFF0F172A),
        accentPrimary = Color(0xFF0F172A),
        onAccentPrimary = Color(0xFFFFFFFF),
        accentSecondary = Color(0xFF334155),
        watchFull = Color(0xFFE11D48),
        watchBase = Color(0xFFE2E7F0),
        watchDotDim = Color(0xFF94A3B8),
        watchDotBright = Color(0xFFFFFFFF),
        glassTint = Color(0xFFFFFFFF),
        glassDefaultAlpha = 0.56f,
        rimColor = Color(0xFF0F172A),
        cornerScale = 1.0f,
        borderWeightScale = 1.0f,
        fontFamily = FontFamily.Default
    )

    // 2. 社会主义现实主义：暖石宣纸 + 庄重朱砂赤金双线章法 + 衬线碑刻体
    ArtStyleMode.SOCIALIST_REALISM -> ArtThemeSpec(
        mode = mode,
        isLight = true,
        canvasBg = Color(0xFFF2EAE0),
        cardBg = Color(0xFFFAF5EC),
        elevatedBg = Color(0xFFE8DDD0),
        sheetBg = Color(0xF8F7F0E4),
        textPrimary = Color(0xFF221714),
        textSecondary = Color(0xFF57423B),
        textMuted = Color(0xFF876E64),
        chromeFg = Color(0xFF8E1818),
        accentPrimary = Color(0xFFA81C1C),
        onAccentPrimary = Color(0xFFFDF8F0),
        accentSecondary = Color(0xFFB7872E),
        watchFull = Color(0xFFB91C1C),
        watchBase = Color(0xFFE2D6C5),
        watchDotDim = Color(0xFFA38B73),
        watchDotBright = Color(0xFFFFF7D6),
        glassTint = Color(0xFFFAF2E6),
        glassDefaultAlpha = 0.68f,
        rimColor = Color(0xFFA81C1C),
        cornerScale = 0.25f,
        borderWeightScale = 1.35f,
        fontFamily = FontFamily.Serif
    )

    // 3. 瑞士国际主义平面风格：米勒-布罗克曼模数网格 + 0dp 纯直角 + 瑞士信号红
    ArtStyleMode.SWISS_INTERNATIONAL -> ArtThemeSpec(
        mode = mode,
        isLight = true,
        canvasBg = Color(0xFFF0F0EC),
        cardBg = Color(0xFFFAFAF8),
        elevatedBg = Color(0xFFE4E4DE),
        sheetBg = Color(0xF8F5F5F2),
        textPrimary = Color(0xFF0D0D0D),
        textSecondary = Color(0xFF383838),
        textMuted = Color(0xFF70706C),
        chromeFg = Color(0xFF0D0D0D),
        accentPrimary = Color(0xFFE62E25),
        onAccentPrimary = Color(0xFFFFFFFF),
        accentSecondary = Color(0xFF0D0D0D),
        watchFull = Color(0xFFE62E25),
        watchBase = Color(0xFFDDDDD7),
        watchDotDim = Color(0xFF8A8A84),
        watchDotBright = Color(0xFFFFFFFF),
        glassTint = Color(0xFFF7F7F4),
        glassDefaultAlpha = 0.74f,
        rimColor = Color(0xFF0D0D0D),
        cornerScale = 0.0f,
        borderWeightScale = 1.25f,
        fontFamily = FontFamily.SansSerif
    )

    // 4. 淡淡护眼：低蓝光暖竹宣纸 + 松烟柔墨 + 青瓷绿选中态
    ArtStyleMode.GENTLE_EYECARE -> ArtThemeSpec(
        mode = mode,
        isLight = true,
        canvasBg = Color(0xFFE5E2D5),
        cardBg = Color(0xFFEEECE1),
        elevatedBg = Color(0xFFDBD7C8),
        sheetBg = Color(0xF7ECE9DD),
        textPrimary = Color(0xFF282D27),
        textSecondary = Color(0xFF4D544B),
        textMuted = Color(0xFF767E73),
        chromeFg = Color(0xFF2F3A31),
        accentPrimary = Color(0xFF3E6B50),
        onAccentPrimary = Color(0xFFF5F4EE),
        accentSecondary = Color(0xFF5D7A68),
        watchFull = Color(0xFFB55446),
        watchBase = Color(0xFFD5D1C3),
        watchDotDim = Color(0xFF8A8E82),
        watchDotBright = Color(0xFFFDFBF5),
        glassTint = Color(0xFFEEECE0),
        glassDefaultAlpha = 0.64f,
        rimColor = Color(0xFF3E6B50),
        cornerScale = 0.85f,
        borderWeightScale = 1.0f,
        fontFamily = FontFamily.Default
    )

    // 5. P 站暗黑橙：纯黑 #000000 舞台 + 标志性 #FF9900 琥珀橙实心黑字徽章
    ArtStyleMode.HUB_STYLE -> ArtThemeSpec(
        mode = mode,
        isLight = false,
        canvasBg = Color(0xFF000000),
        cardBg = Color(0xFF141414),
        elevatedBg = Color(0xFF1F1F1F),
        sheetBg = Color(0xF80D0D0D),
        textPrimary = Color(0xFFF5F5F5),
        textSecondary = Color(0xFFB8B8B8),
        textMuted = Color(0xFF757575),
        chromeFg = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFFFF9900),
        onAccentPrimary = Color(0xFF000000),
        accentSecondary = Color(0xFFFF9900),
        watchFull = Color(0xFFFF9900),
        watchBase = Color(0xFF222222),
        watchDotDim = Color(0xFF555555),
        watchDotBright = Color(0xFFFFFFFF),
        glassTint = Color(0xFF0A0A0A),
        glassDefaultAlpha = 0.48f,
        rimColor = Color(0xFFFF9900),
        cornerScale = 0.34f,
        borderWeightScale = 1.15f,
        fontFamily = FontFamily.SansSerif
    )

    // 6. 构成主义：李西茨基红楔与罗德琴科斜向几何结构 + 0dp 锐角 + 碳黑羊皮纸碰撞
    ArtStyleMode.CONSTRUCTIVISM -> ArtThemeSpec(
        mode = mode,
        isLight = false,
        canvasBg = Color(0xFF131210),
        cardBg = Color(0xFF1D1B18),
        elevatedBg = Color(0xFF292621),
        sheetBg = Color(0xF8161512),
        textPrimary = Color(0xFFEFE9DC),
        textSecondary = Color(0xFFC4BCAC),
        textMuted = Color(0xFF878073),
        chromeFg = Color(0xFFEFE9DC),
        accentPrimary = Color(0xFFD9251D),
        onAccentPrimary = Color(0xFFF6F2EA),
        accentSecondary = Color(0xFFD8CFC0),
        watchFull = Color(0xFFD9251D),
        watchBase = Color(0xFF2A2723),
        watchDotDim = Color(0xFF696257),
        watchDotBright = Color(0xFFF6F2EA),
        glassTint = Color(0xFF191714),
        glassDefaultAlpha = 0.52f,
        rimColor = Color(0xFFEFE9DC),
        cornerScale = 0.0f,
        borderWeightScale = 1.45f,
        fontFamily = FontFamily.Monospace
    )

    // 7. 抑灰：暗房中性消色灰（零纯黑纯白反差眩光，客观审阅色彩）
    ArtStyleMode.MUTED_ASH -> ArtThemeSpec(
        mode = mode,
        isLight = false,
        canvasBg = Color(0xFF1B1D20),
        cardBg = Color(0xFF23262B),
        elevatedBg = Color(0xFF2C3036),
        sheetBg = Color(0xF61E2024),
        textPrimary = Color(0xFFD5D9E0),
        textSecondary = Color(0xFFA0A7B2),
        textMuted = Color(0xFF727985),
        chromeFg = Color(0xFFD5D9E0),
        accentPrimary = Color(0xFF9BA3B0),
        onAccentPrimary = Color(0xFF16181B),
        accentSecondary = Color(0xFF838B98),
        watchFull = Color(0xFFB55B65),
        watchBase = Color(0xFF2B2F36),
        watchDotDim = Color(0xFF565C68),
        watchDotBright = Color(0xFFE2E6EC),
        glassTint = Color(0xFF202328),
        glassDefaultAlpha = 0.32f,
        rimColor = Color(0xFFAAB2BF),
        cornerScale = 0.72f,
        borderWeightScale = 0.9f,
        fontFamily = FontFamily.Default
    )

    // 8. 反思：塔可夫斯基式深渊水银镜面 + 水平线倒影涟漪 + 哲思衬线体
    ArtStyleMode.REFLECTION -> ArtThemeSpec(
        mode = mode,
        isLight = false,
        canvasBg = Color(0xFF070A10),
        cardBg = Color(0xFF0E141E),
        elevatedBg = Color(0xFF16202E),
        sheetBg = Color(0xF5090D14),
        textPrimary = Color(0xFFE4ECF5),
        textSecondary = Color(0xFFA9B9CC),
        textMuted = Color(0xFF6B7D94),
        chromeFg = Color(0xFFE4ECF5),
        accentPrimary = Color(0xFFCBD5E1),
        onAccentPrimary = Color(0xFF080C12),
        accentSecondary = Color(0xFF7DD3FC),
        watchFull = Color(0xFF67C6F5),
        watchBase = Color(0xFF151E2B),
        watchDotDim = Color(0xFF3E5066),
        watchDotBright = Color(0xFFF0F9FF),
        glassTint = Color(0xFF0A101A),
        glassDefaultAlpha = 0.14f,
        rimColor = Color(0xFFCBD5E1),
        cornerScale = 0.88f,
        borderWeightScale = 1.0f,
        fontFamily = FontFamily.Serif
    )
}

val LocalArtTheme = staticCompositionLocalOf { artThemeFor(ArtStyleMode.OBSIDIAN_CRYSTAL) }

// Dynamic theme-aware colors so all screens react instantaneously when ArtStyleMode changes
val BgDeep: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.canvasBg

val BgCard: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.cardBg

val BgElevated: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.elevatedBg

val ChromeWhite: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.chromeFg

val WatchRuby: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.watchFull

val TextPrimary: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.textPrimary

val TextSecondary: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.textSecondary

val TextMuted: Color
    @Composable @ReadOnlyComposable
    get() = LocalArtTheme.current.textMuted

val GlassTextShadow = Shadow(
    color = Color(0x9E000000),
    offset = Offset(0f, 1.2f),
    blurRadius = 4.5f
)

val LightGlassTextShadow = Shadow(
    color = Color(0x66FFFFFF),
    offset = Offset(0f, 0.8f),
    blurRadius = 2.5f
)

val GlassTextStyle: TextStyle
    @Composable @ReadOnlyComposable
    get() {
        val art = LocalArtTheme.current
        return TextStyle(
            fontFamily = art.fontFamily,
            shadow = if (art.isLight) LightGlassTextShadow else GlassTextShadow
        )
    }

@Composable
fun LanMediaTheme(
    artStyle: ArtStyleMode = ArtStyleMode.OBSIDIAN_CRYSTAL,
    content: @Composable () -> Unit
) {
    val artSpec = remember(artStyle) { artThemeFor(artStyle) }
    val scheme = remember(artSpec) {
        if (artSpec.isLight) {
            lightColorScheme(
                primary = artSpec.accentPrimary,
                onPrimary = artSpec.onAccentPrimary,
                secondary = artSpec.accentSecondary,
                tertiary = artSpec.watchFull,
                background = artSpec.canvasBg,
                onBackground = artSpec.textPrimary,
                surface = artSpec.cardBg,
                onSurface = artSpec.textPrimary,
                surfaceVariant = artSpec.elevatedBg,
                onSurfaceVariant = artSpec.textSecondary,
                outline = artSpec.rimColor.copy(alpha = 0.22f)
            )
        } else {
            darkColorScheme(
                primary = artSpec.accentPrimary,
                onPrimary = artSpec.onAccentPrimary,
                secondary = artSpec.accentSecondary,
                tertiary = artSpec.watchFull,
                background = artSpec.canvasBg,
                onBackground = artSpec.textPrimary,
                surface = artSpec.cardBg,
                onSurface = artSpec.textPrimary,
                surfaceVariant = artSpec.elevatedBg,
                onSurfaceVariant = artSpec.textSecondary,
                outline = artSpec.rimColor.copy(alpha = 0.22f)
            )
        }
    }
    val typography = remember(artSpec.fontFamily) {
        val def = Typography()
        if (artSpec.fontFamily == FontFamily.Default) def
        else Typography(
            displayLarge = def.displayLarge.copy(fontFamily = artSpec.fontFamily),
            headlineMedium = def.headlineMedium.copy(fontFamily = artSpec.fontFamily),
            titleLarge = def.titleLarge.copy(fontFamily = artSpec.fontFamily),
            titleMedium = def.titleMedium.copy(fontFamily = artSpec.fontFamily),
            titleSmall = def.titleSmall.copy(fontFamily = artSpec.fontFamily),
            bodyLarge = def.bodyLarge.copy(fontFamily = artSpec.fontFamily),
            bodyMedium = def.bodyMedium.copy(fontFamily = artSpec.fontFamily),
            bodySmall = def.bodySmall.copy(fontFamily = artSpec.fontFamily),
            labelLarge = def.labelLarge.copy(fontFamily = artSpec.fontFamily),
            labelMedium = def.labelMedium.copy(fontFamily = artSpec.fontFamily),
            labelSmall = def.labelSmall.copy(fontFamily = artSpec.fontFamily)
        )
    }

    CompositionLocalProvider(LocalArtTheme provides artSpec) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content
        )
    }
}

object Formatters {
    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatRelativeTime(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "刚刚"
            diffSec < 3600L -> "${diffSec / 60L} 分钟前"
            diffSec < 86400L -> "${diffSec / 3600L} 小时前"
            diffSec < 86400L * 7 -> "${diffSec / 86400L} 天前"
            else -> SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(epochMs))
        }
    }
}
