package com.lanmediabrowser.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary

/**
 * Avant-Garde Restrained Spatial Component Kit:
 * Replaces generic stock Android Material3 widgets (FilterChip, OutlinedTextField, TabRow, Switch, Button, Sheet)
 * with precision-machined obsidian surfaces, directional 0.65dp specular catchlights, and spring physics.
 */

/**
 * Ultra-fast `drawWithCache` architectural obsidian surface with directional -45°/+135° specular rim hairline.
 * Safe to use inside scrolling LazyColumn / VirtualizedMediaGrid at 120Hz (`0` offscreen layers).
 */
fun Modifier.obsidianSpecularCard(
    cornerRadius: Dp = 18.dp,
    selected: Boolean = false,
    fillAlpha: Float = if (selected) 0.13f else 0.045f,
    baseColor: Color = Color(0xFF0C0E14)
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .drawWithCache {
        val rPx = cornerRadius.toPx()
        val cr = CornerRadius(rPx, rPx)
        val strokeW = (if (selected) 0.90.dp else 0.65.dp).toPx()
        val bodyBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = fillAlpha),
                baseColor.copy(alpha = 0.88f)
            )
        )
        val rimBrush = Brush.linearGradient(
            0.00f to Color.White.copy(alpha = if (selected) 0.82f else 0.34f),
            0.22f to Color.White.copy(alpha = if (selected) 0.24f else 0.08f),
            0.78f to Color.White.copy(alpha = if (selected) 0.18f else 0.05f),
            1.00f to Color.White.copy(alpha = if (selected) 0.56f else 0.22f),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        onDrawBehind {
            drawRoundRect(color = baseColor, cornerRadius = cr)
            drawRoundRect(brush = bodyBrush, cornerRadius = cr)
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokeW * 0.5f, strokeW * 0.5f),
                size = Size((size.width - strokeW).coerceAtLeast(1f), (size.height - strokeW).coerceAtLeast(1f)),
                cornerRadius = cr,
                style = Stroke(width = strokeW)
            )
        }
    }

/**
 * Floating refractive Liquid Glass capsule pill for top filter bars (`全部`, `仅视频`, `仅图片`, `模糊快筛`, etc.).
 * Uses genuine live AGSL Snell refraction + dispersion over the scrolling media grid!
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
    LiquidGlassSurface(
        cornerRadius = 99.dp,
        blurRadius = 1.2.dp,
        refractionThickness = 11.dp,
        refractionStrength = 34.dp,
        tintColor = if (selected) Color.White else Color(0xFF07090E),
        tintAlpha = if (selected) 0.14f else 0.06f,
        borderBoost = if (selected) 1.48f else 1.0f,
        shadowElevation = 4.dp,
        modifier = modifier.tactileGlassClickable(
            isParentScrollingProvider = isScrolling,
            pressScale = 0.94f,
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
            } else if (selected) {
                Box(
                    modifier = Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
            Text(
                text = text,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.84f),
                style = GlassTextStyle.copy(letterSpacing = 0.15.sp),
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

/**
 * Precision Modal Bottom Sheet with obsidian-graphite depth, custom luminous drag handle, and top specular rim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpatialModalSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = Color(0xF5080A0F),
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val topGlow = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            0.22f to Color.White.copy(alpha = 0.48f),
                            0.50f to Color.White.copy(alpha = 0.82f),
                            0.78f to Color.White.copy(alpha = 0.48f),
                            1.0f to Color.Transparent
                        )
                        onDrawBehind {
                            drawLine(
                                brush = topGlow,
                                start = Offset(0f, 0.6.dp.toPx()),
                                end = Offset(size.width, 0.6.dp.toPx()),
                                strokeWidth = 0.9.dp.toPx()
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
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.26f))
                )
            }
        },
        content = content
    )
}

/**
 * Replaces stock Material3 FilterChip inside sheets with a sleek obsidian-specular choice capsule.
 */
@Composable
fun SpatialChoicePill(
    text: String,
    selected: Boolean,
    isScrolling: (() -> Boolean)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .obsidianSpecularCard(cornerRadius = 99.dp, selected = selected)
            .tactileGlassClickable(
                isParentScrollingProvider = isScrolling,
                pressScale = 0.95f,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 7.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.5.dp)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
        Text(
            text = text,
            color = if (selected) Color.White else TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            letterSpacing = 0.15.sp
        )
    }
}

/**
 * Replaces stock Material3 TabRow with an iOS-26-style sliding luminous capsule segmented control.
 */
@Composable
fun SpatialSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val safeIdx = selectedIndex.coerceIn(0, options.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(Color(0xFF0E1118))
            .border(0.65.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(99.dp))
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / options.size
        val targetOffset by animateDpAsState(
            targetValue = segWidth * safeIdx,
            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
            label = "segSlide"
        )

        Box(
            modifier = Modifier
                .offset(x = targetOffset)
                .width(segWidth)
                .fillMaxHeight()
                .obsidianSpecularCard(cornerRadius = 99.dp, selected = true, fillAlpha = 0.18f, baseColor = Color(0xFF191E29))
        )

        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { idx, title ->
                val active = idx == safeIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tactileGlassClickable(pressScale = 0.98f) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        color = if (active) Color.White else TextMuted,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/**
 * Replaces stock Material3 Switch with a restrained monochrome precision capsule switch.
 */
@Composable
fun SpatialToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 600f),
        label = "switchThumb"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color.White.copy(alpha = 0.90f) else Color(0xFF161A24),
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF07090D) else Color.White.copy(alpha = 0.72f),
        label = "switchKnob"
    )

    Box(
        modifier = modifier
            .width(44.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(trackColor)
            .border(
                0.7.dp,
                if (checked) Color.White else Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(99.dp)
            )
            .tactileGlassClickable(pressScale = 0.94f) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/**
 * Replaces clunky Material3 OutlinedTextField with a recessed obsidian capsule input (16sp IME-friendly, no cutout).
 */
@Composable
fun SpatialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(
            text = label,
            color = if (focused) TextSecondary else TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color(0xFF0D1017))
                .border(
                    width = if (focused) 0.95.dp else 0.65.dp,
                    color = if (focused) Color.White.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(13.dp)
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
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

/**
 * Precision primary pearl action button & secondary specular obsidian action button.
 */
@Composable
fun SpatialPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .height(43.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (enabled) Color(0xFFF8FAFC) else Color.White.copy(alpha = 0.25f))
            .tactileGlassClickable(enabled = enabled, pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color(0xFF07090D),
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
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
            .obsidianSpecularCard(cornerRadius = 13.dp, selected = false, fillAlpha = 0.08f)
            .tactileGlassClickable(pressScale = 0.96f, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp
        )
    }
}
