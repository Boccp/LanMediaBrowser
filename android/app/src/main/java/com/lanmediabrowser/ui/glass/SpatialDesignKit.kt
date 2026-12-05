package com.lanmediabrowser.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import com.lanmediabrowser.ui.theme.artThemeFor

/**
 * Theme-adaptive `drawWithCache` architectural card surface (`0` offscreen layers, 120Hz safe).
 * Automatically adapts corner geometry (`0dp` Swiss/Constructivist right angles vs organic iOS curves),
 * border weight, light/dark surface luminance, and brand accents (e.g. Hub solid #FF9900 selection).
 */
fun Modifier.obsidianSpecularCard(
    cornerRadius: Dp = 18.dp,
    selected: Boolean = false,
    fillAlpha: Float = -1f,
    baseColor: Color? = null
): Modifier = composed {
    val art = LocalArtTheme.current
    val scaledRadius = (cornerRadius.value * art.cornerScale).coerceAtLeast(0f).dp
    val resolvedBase = baseColor ?: if (selected && art.mode == ArtStyleMode.HUB_STYLE) {
        art.accentPrimary
    } else if (selected && art.isLight) {
        art.elevatedBg
    } else {
        art.cardBg
    }

    val resolvedOverlayAlpha = when {
        selected && art.mode == ArtStyleMode.HUB_STYLE -> 0f
        fillAlpha >= 0f -> if (art.isLight) (fillAlpha * 0.45f) else fillAlpha
        selected -> if (art.isLight) 0.08f else 0.14f
        else -> if (art.isLight) 0.0f else 0.045f
    }

    val rimTint = if (selected) art.accentPrimary else art.rimColor
    val wScale = art.borderWeightScale
    val isLight = art.isLight

    this
        .clip(RoundedCornerShape(scaledRadius))
        .drawWithCache {
            val rPx = scaledRadius.toPx()
            val cr = CornerRadius(rPx, rPx)
            val strokeW = ((if (selected) 1.05f else 0.68f) * wScale).dp.toPx()
            val overlayCol = if (isLight) art.accentPrimary.copy(alpha = resolvedOverlayAlpha)
            else Color.White.copy(alpha = resolvedOverlayAlpha)

            val rimBrush = Brush.linearGradient(
                0.00f to rimTint.copy(alpha = if (selected) 0.88f else (if (isLight) 0.22f else 0.34f)),
                0.50f to rimTint.copy(alpha = if (selected) 0.42f else (if (isLight) 0.12f else 0.07f)),
                1.00f to rimTint.copy(alpha = if (selected) 0.68f else (if (isLight) 0.18f else 0.22f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            onDrawBehind {
                drawRoundRect(color = resolvedBase, cornerRadius = cr)
                if (resolvedOverlayAlpha > 0.005f) {
                    drawRoundRect(color = overlayCol, cornerRadius = cr)
                }
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                    size = Size((size.width - strokeW).coerceAtLeast(1f), (size.height - strokeW).coerceAtLeast(1f)),
                    cornerRadius = cr,
                    style = Stroke(width = strokeW)
                )
            }
        }
}

/**
 * Floating refractive Liquid Glass filter capsule (`全部`, `仅视频`, `仅图片`, etc.),
 * preserving translucent refractive glass on default `OBSIDIAN_CRYSTAL` while honoring
 * signature active badges (e.g. `#FF9900` amber + black text on `HUB_STYLE`, Signal Red on `SWISS_INTERNATIONAL`).
 */
@Composable
fun RefractiveFilterCapsule(
    text: String,
    selected: Boolean,
    leadingContent: (@Composable () -> Unit)? = null,
    isScrolling: (() -> Boolean)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    val useSolidAccentBadge = selected && (
        art.mode == ArtStyleMode.HUB_STYLE ||
            art.mode == ArtStyleMode.SWISS_INTERNATIONAL ||
            art.mode == ArtStyleMode.SOCIALIST_REALISM ||
            art.mode == ArtStyleMode.CONSTRUCTIVISM ||
            art.mode == ArtStyleMode.GENTLE_EYECARE ||
            art.mode == ArtStyleMode.RADIANT_WHITE
        )

    val fgColor = when {
        useSolidAccentBadge -> art.onAccentPrimary
        selected -> art.textPrimary
        else -> art.textPrimary.copy(alpha = 0.86f)
    }

    LiquidGlassSurface(
        cornerRadius = 99.dp,
        blurRadius = 1.2.dp,
        refractionThickness = 11.dp,
        refractionStrength = 34.dp,
        tintColor = when {
            useSolidAccentBadge -> art.accentPrimary
            selected -> Color.White
            else -> art.glassTint
        },
        tintAlpha = when {
            useSolidAccentBadge -> 0.90f
            selected -> 0.14f
            else -> -1f
        },
        borderBoost = if (selected) 1.48f else 1.0f,
        shadowElevation = 4.dp,
        modifier = modifier.tactileGlassClickable(
            isParentScrollingProvider = isScrolling,
            pressScale = 0.96f,
            onClick = onClick
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.5.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            } else if (selected && !useSolidAccentBadge) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(fgColor)
                )
            }
            Text(
                text = text,
                color = fgColor,
                style = if (useSolidAccentBadge) TextStyle(fontFamily = art.fontFamily) else GlassTextStyle,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpatialModalSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit
) {
    val art = LocalArtTheme.current
    val topRadius = (30f * art.cornerScale).coerceAtLeast(0f).dp
    val rimCol = art.rimColor

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius),
        containerColor = art.sheetBg,
        scrimColor = Color.Black.copy(alpha = if (art.isLight) 0.36f else 0.62f),
        dragHandle = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val topGlow = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            0.22f to rimCol.copy(alpha = 0.42f),
                            0.50f to rimCol.copy(alpha = 0.76f),
                            0.78f to rimCol.copy(alpha = 0.42f),
                            1.0f to Color.Transparent
                        )
                        onDrawBehind {
                            drawLine(
                                brush = topGlow,
                                start = Offset(0f, 0.6.dp.toPx()),
                                end = Offset(size.width, 0.6.dp.toPx()),
                                strokeWidth = (0.9f * art.borderWeightScale).dp.toPx()
                            )
                        }
                    }
                    .padding(top = 11.dp, bottom = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape((99f * art.cornerScale).dp))
                        .background(art.textMuted.copy(alpha = 0.42f))
                )
            }
        },
        content = content
    )
}

@Composable
fun SpatialChoicePill(
    text: String,
    selected: Boolean,
    isScrolling: (() -> Boolean)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    val isHubSelected = selected && art.mode == ArtStyleMode.HUB_STYLE
    val fg = when {
        isHubSelected -> art.onAccentPrimary
        selected -> art.textPrimary
        else -> art.textSecondary
    }
    Row(
        modifier = modifier
            .obsidianSpecularCard(cornerRadius = 99.dp, selected = selected)
            .tactileGlassClickable(
                isParentScrollingProvider = isScrolling,
                pressScale = 0.96f,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 7.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.5.dp)
    ) {
        if (selected && !isHubSelected) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(art.accentPrimary)
            )
        }
        Text(
            text = text,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            letterSpacing = 0.15.sp
        )
    }
}

/**
 * Live visual swatch card for switching between the 9 ArtStyleModes inside Appearance Settings.
 */
@Composable
fun ArtStyleSwatchCard(
    mode: ArtStyleMode,
    selected: Boolean,
    isScrolling: () -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewSpec = remember(mode) { artThemeFor(mode) }
    val curArt = LocalArtTheme.current
    val cardR = (14f * curArt.cornerScale).coerceAtLeast(0f).dp

    Row(
        modifier = modifier
            .obsidianSpecularCard(cornerRadius = 15.dp, selected = selected)
            .tactileGlassClickable(
                isParentScrollingProvider = isScrolling,
                pressScale = 0.96f,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Miniature live color & geometry swatch
        Canvas(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape((8f * previewSpec.cornerScale).coerceAtLeast(0f).dp))
                .border(
                    0.75.dp,
                    previewSpec.rimColor.copy(alpha = 0.40f),
                    RoundedCornerShape((8f * previewSpec.cornerScale).coerceAtLeast(0f).dp)
                )
        ) {
            drawRect(previewSpec.canvasBg)
            drawRect(
                color = previewSpec.cardBg,
                topLeft = Offset(size.width * 0.16f, size.height * 0.20f),
                size = Size(size.width * 0.68f, size.height * 0.60f)
            )
            if (previewSpec.cornerScale <= 0.05f) {
                val sq = size.minDimension * 0.32f
                drawRect(
                    color = previewSpec.watchFull,
                    topLeft = Offset(size.width * 0.52f, size.height * 0.48f),
                    size = Size(sq, sq)
                )
            } else {
                drawCircle(
                    color = previewSpec.watchFull,
                    radius = size.minDimension * 0.18f,
                    center = Offset(size.width * 0.68f, size.height * 0.64f)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mode.label,
                color = TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mode.tag,
                color = TextMuted,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SpatialSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val art = LocalArtTheme.current
    val safeIdx = selectedIndex.coerceIn(0, options.lastIndex)
    val trackR = (99f * art.cornerScale).coerceAtLeast(0f).dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(trackR))
            .background(art.elevatedBg)
            .border(0.65.dp, art.rimColor.copy(alpha = 0.16f), RoundedCornerShape(trackR))
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / options.size
        val targetOffset by animateDpAsState(
            targetValue = segWidth * safeIdx,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "segSlide"
        )

        Box(
            modifier = Modifier
                .offset(x = targetOffset)
                .width(segWidth)
                .fillMaxHeight()
                .obsidianSpecularCard(
                    cornerRadius = 99.dp,
                    selected = true,
                    baseColor = if (art.mode == ArtStyleMode.HUB_STYLE) art.accentPrimary else art.cardBg
                )
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { idx, title ->
                val active = idx == safeIdx
                val labelCol = when {
                    active && art.mode == ArtStyleMode.HUB_STYLE -> art.onAccentPrimary
                    active -> TextPrimary
                    else -> TextMuted
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tactileGlassClickable(pressScale = 0.98f) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = labelCol,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
fun SpatialToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 600f),
        label = "switchThumb"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) art.accentPrimary else art.elevatedBg,
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) art.onAccentPrimary else art.textSecondary,
        label = "switchKnob"
    )
    val rDp = (99f * art.cornerScale).coerceAtLeast(2f).dp

    Box(
        modifier = modifier
            .width(44.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(rDp))
            .background(trackColor)
            .border(
                0.7.dp,
                if (checked) art.accentPrimary else art.rimColor.copy(alpha = 0.22f),
                RoundedCornerShape(rDp)
            )
            .tactileGlassClickable(pressScale = 0.94f) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(RoundedCornerShape(rDp))
                .background(thumbColor)
        )
    }
}

@Composable
fun SpatialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    var focused by remember { mutableStateOf(false) }
    val rDp = (13f * art.cornerScale).coerceAtLeast(0f).dp
    Column(modifier = modifier) {
        Text(
            text = label,
            color = if (focused) TextSecondary else TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(rDp))
                .background(art.elevatedBg)
                .border(
                    width = if (focused) 1.1.dp else 0.7.dp,
                    color = if (focused) art.accentPrimary else art.rimColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(rDp)
                )
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, color = TextMuted, fontSize = 14.sp, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = TextPrimary,
                    fontFamily = art.fontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(art.accentPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

@Composable
fun SpatialPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val art = LocalArtTheme.current
    val rDp = (13f * art.cornerScale).coerceAtLeast(0f).dp
    Box(
        modifier = modifier
            .height(43.dp)
            .clip(RoundedCornerShape(rDp))
            .background(if (enabled) art.accentPrimary else art.accentPrimary.copy(alpha = 0.32f))
            .tactileGlassClickable(enabled = enabled, pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = art.onAccentPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SpatialSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(43.dp)
            .obsidianSpecularCard(cornerRadius = 13.dp, selected = false)
            .tactileGlassClickable(pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
