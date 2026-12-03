package com.lanmediabrowser.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Restrained iOS 26 Achromatic + Single Semantic Hue Palette:
 * - Zero competing cyan/gold/green/blue neon clutter.
 * - Pure neutral obsidian canvas + crystal-white specular glass chrome, letting media thumbnails & videos provide all natural color.
 * - A single semantic hue (WatchRuby) is reserved strictly for watch completion & locator focus.
 */
val BgDeep = Color(0xFF07080B)
val BgCard = Color(0xFF111319)
val BgElevated = Color(0xFF191C24)
val BorderSubtle = Color(0x33FFFFFF)

// Neutral luminous white/silver chrome accents (replaces multi-color clutter)
val ChromeWhite = Color(0xFFF8FAFC)
val ChromeSilver = Color(0xFFE2E8F0)
val WatchRuby = Color(0xFFFF3B5C)
val WatchRubySoft = Color(0xFF232834)

// Legacy aliases unified onto restrained palette so all components stay visually cohesive
val AccentCyan = ChromeWhite
val AccentBlue = Color(0xFFD8E0EC)
val AccentGold = WatchRuby
val AccentGreen = ChromeSilver

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xB8F1F5F9)
val TextMuted = Color(0x73E2E8F0)

/**
 * Crisp micro optical drop-shadow so white typography inside transparent Liquid Glass
 * stays effortlessly legible even when bright white thumbnails pass directly underneath.
 */
val GlassTextShadow = Shadow(
    color = Color(0xA6000000),
    offset = Offset(0f, 1.5f),
    blurRadius = 5f
)

val GlassTextStyle = TextStyle(shadow = GlassTextShadow)

private val RestrainedDarkScheme = darkColorScheme(
    primary = ChromeWhite,
    onPrimary = Color(0xFF090B10),
    secondary = ChromeSilver,
    onSecondary = Color(0xFF090B10),
    tertiary = WatchRuby,
    background = BgDeep,
    onBackground = TextPrimary,
    surface = BgCard,
    onSurface = TextPrimary,
    surfaceVariant = BgElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle
)

@Composable
fun LanMediaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RestrainedDarkScheme,
        content = content
    )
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
