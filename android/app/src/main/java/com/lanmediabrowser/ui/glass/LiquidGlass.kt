package com.lanmediabrowser.ui.glass

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.artThemeFor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

@Stable
class LiquidBackdropState(
    val layer: GraphicsLayer
) {
    var rootOffset by mutableStateOf(Offset.Zero)
    var frameSignal by mutableFloatStateOf(0f)
}

val LocalLiquidBackdrop = compositionLocalOf<LiquidBackdropState?> { null }

fun Modifier.recordLiquidBackdrop(
    backdropState: LiquidBackdropState,
    scrollSignal: Float = 0f,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    return this
        .onGloballyPositioned { coords ->
            backdropState.rootOffset = coords.positionInRoot()
        }
        .drawWithContent {
            backdropState.frameSignal = scrollSignal
            backdropState.layer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(backdropState.layer)
        }
}

private const val LIQUID_GLASS_STUDIO_AGSL = """
    uniform shader content;
    uniform float2 uLayerSize;
    uniform float2 uBoxSize;
    uniform float uCornerRadius;
    uniform float uRefThickness;
    uniform float uRefPull;
    uniform float uFresnelRange;
    uniform float uGlareFactor;
    uniform float4 uTint;

    float sdRoundRect(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + r;
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 fragCoord) {
        float2 center = uLayerSize * 0.5;
        float2 halfBox = uBoxSize * 0.5;
        float r = min(uCornerRadius, min(halfBox.x, halfBox.y));
        float2 p = fragCoord - center;
        float d = sdRoundRect(p, halfBox, r);
        float insidePx = max(-d, 0.0);

        float eps = 1.25;
        float dx = sdRoundRect(p + float2(eps, 0.0), halfBox, r) - sdRoundRect(p - float2(eps, 0.0), halfBox, r);
        float dy = sdRoundRect(p + float2(0.0, eps), halfBox, r) - sdRoundRect(p - float2(0.0, eps), halfBox, r);
        float2 normal = normalize(float2(dx, dy) + float2(0.00001, 0.00001));

        float edgeFactor = 0.0;
        if (insidePx < uRefThickness) {
            float xRatio = clamp(1.0 - insidePx / max(uRefThickness, 1.0), 0.0, 1.0);
            float sinI = clamp(xRatio * xRatio, 0.0, 0.998);
            float thetaI = asin(sinI);
            float thetaT = asin(clamp(sinI / 1.42, 0.0, 0.998));
            edgeFactor = -tan(thetaT - thetaI);
        }

        float2 baseShift = -normal * edgeFactor * uRefPull;
        float2 minBound = float2(1.0, 1.0);
        float2 maxBound = max(uLayerSize - float2(1.0, 1.0), minBound);

        float2 uvR = clamp(fragCoord + baseShift * 1.14, minBound, maxBound);
        float2 uvG = clamp(fragCoord + baseShift * 1.00, minBound, maxBound);
        float2 uvB = clamp(fragCoord + baseShift * 0.86, minBound, maxBound);

        half4 col;
        col.r = content.eval(uvR).r;
        col.g = content.eval(uvG).g;
        col.b = content.eval(uvB).b;
        col.a = 1.0;

        col.rgb = mix(col.rgb, half3(uTint.rgb), half(uTint.a));

        float rimRatio = clamp(1.0 - insidePx / max(uFresnelRange, 1.0), 0.0, 1.0);
        float fresnelWhisper = pow(rimRatio, 4.8) * 0.038;

        float crestDist = (insidePx - 1.35) / 1.65;
        float lipCrest = exp(-crestDist * crestDist);
        float primaryCatch = pow(max(dot(normal, float2(-0.6691, -0.7431)), 0.0), 4.6);
        float secondaryCatch = pow(max(dot(normal, float2(0.6691, 0.7431)), 0.0), 6.2) * 0.62;
        float specularLip = lipCrest * (primaryCatch + secondaryCatch) * uGlareFactor;

        float2 boxUv = p / max(uBoxSize, float2(1.0, 1.0));
        float diagPlane = boxUv.x * 0.58 + boxUv.y * 0.81;
        float mineralLuster = exp(-pow((diagPlane + 0.24) * 5.8, 2.0)) * 0.026;

        half specTotal = half(fresnelWhisper + specularLip + mineralLuster);
        col.rgb = clamp(col.rgb + half3(specTotal), half3(0.0), half3(1.0));

        return col;
    }
"""

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    blurRadius: Dp = 1.35.dp,
    refractionThickness: Dp = 19.dp,
    refractionStrength: Dp = 42.dp,
    tintColor: Color? = null,
    tintAlpha: Float = -1f,
    borderBoost: Float = 1.0f,
    shadowElevation: Dp = 6.dp,
    forceCinemaDark: Boolean = false,
    backdrop: LiquidBackdropState? = LocalLiquidBackdrop.current,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val activeArt = if (forceCinemaDark) remember { artThemeFor(ArtStyleMode.OBSIDIAN_CRYSTAL) } else LocalArtTheme.current
    val density = LocalDensity.current

    val scaledRadiusDp = (cornerRadius.value * activeArt.cornerScale).coerceAtLeast(0f).dp
    val shape = RoundedCornerShape(scaledRadiusDp)
    var boxPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val cornerPx = with(density) { scaledRadiusDp.toPx() }
    val effectiveBlurDp = if (blurRadius > 5.dp) 1.8.dp else blurRadius

    val resolvedTintColor = tintColor ?: activeArt.glassTint
    val resolvedTintAlpha = when {
        tintAlpha >= 0f -> if (activeArt.isLight) (tintAlpha + 0.44f).coerceIn(0.42f, 0.82f) else tintAlpha.coerceIn(0f, 0.56f)
        else -> activeArt.glassDefaultAlpha
    }

    val blurPx = with(density) { effectiveBlurDp.toPx() }
    val requestedRefThickPx = with(density) { refractionThickness.toPx() }
    val requestedRefPullPx = with(density) {
        (if (refractionStrength < 18.dp) 34.dp else refractionStrength).toPx()
    }
    val fresnelRangePx = with(density) { 2.7.dp.toPx() }
    val bleedPx = with(density) { 26.dp.roundToPx() }

    val extWidth = if (boxSize.width > 0) boxSize.width + bleedPx * 2 else 0
    val extHeight = if (boxSize.height > 0) boxSize.height + bleedPx * 2 else 0

    val composeRenderEffect = remember(
        extWidth,
        extHeight,
        boxSize,
        cornerPx,
        blurPx,
        requestedRefThickPx,
        requestedRefPullPx,
        fresnelRangePx,
        resolvedTintColor,
        resolvedTintAlpha,
        borderBoost
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && boxSize.width > 4 && boxSize.height > 4) {
            runCatching {
                val minDim = min(boxSize.width, boxSize.height).toFloat()
                val adaptiveRefThick = min(requestedRefThickPx, minDim * 0.42f).coerceAtLeast(6f)
                val adaptiveRefPull = requestedRefPullPx * (adaptiveRefThick / requestedRefThickPx.coerceAtLeast(1f)).coerceIn(0.62f, 1.0f)

                val shader = RuntimeShader(LIQUID_GLASS_STUDIO_AGSL).apply {
                    setFloatUniform("uLayerSize", extWidth.toFloat(), extHeight.toFloat())
                    setFloatUniform("uBoxSize", boxSize.width.toFloat(), boxSize.height.toFloat())
                    setFloatUniform("uCornerRadius", cornerPx)
                    setFloatUniform("uRefThickness", adaptiveRefThick)
                    setFloatUniform("uRefPull", adaptiveRefPull)
                    setFloatUniform("uFresnelRange", fresnelRangePx)
                    setFloatUniform("uGlareFactor", (0.76f * borderBoost).coerceIn(0.30f, 1.15f))
                    setFloatUniform("uTint", resolvedTintColor.red, resolvedTintColor.green, resolvedTintColor.blue, resolvedTintAlpha)
                }
                val glass = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                if (blurPx >= 0.6f) {
                    val microBlur = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                    AndroidRenderEffect.createChainEffect(glass, microBlur).asComposeRenderEffect()
                } else {
                    glass.asComposeRenderEffect()
                }
            }.getOrNull()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx >= 0.6f) {
            runCatching {
                AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
            }.getOrNull()
        } else {
            null
        }
    }

    val effectiveShadow = if (
        activeArt.mode == ArtStyleMode.SWISS_INTERNATIONAL ||
        activeArt.mode == ArtStyleMode.CONSTRUCTIVISM ||
        activeArt.mode == ArtStyleMode.SOCIALIST_REALISM
    ) 0.dp else shadowElevation

    Box(
        contentAlignment = contentAlignment,
        modifier = modifier
            .onGloballyPositioned { coords ->
                boxPosInRoot = coords.positionInRoot()
                boxSize = coords.size
            }
            .then(
                if (effectiveShadow > 0.dp) {
                    Modifier.shadow(
                        elevation = effectiveShadow,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = if (activeArt.isLight) 0.08f else 0.22f),
                        spotColor = Color.Black.copy(alpha = if (activeArt.isLight) 0.14f else 0.34f)
                    )
                } else Modifier
            )
            .clip(shape)
    ) {
        if (backdrop != null && composeRenderEffect != null && boxSize.width > 0 && boxSize.height > 0) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val w = (constraints.maxWidth + bleedPx * 2).coerceAtLeast(1)
                        val h = (constraints.maxHeight + bleedPx * 2).coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(-bleedPx, -bleedPx)
                        }
                    }
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        renderEffect = composeRenderEffect
                    }
                    .drawBehind {
                        @Suppress("UNUSED_VARIABLE")
                        val syncFrame = backdrop.frameSignal
                        val dx = backdrop.rootOffset.x - boxPosInRoot.x + bleedPx.toFloat()
                        val dy = backdrop.rootOffset.y - boxPosInRoot.y + bleedPx.toFloat()
                        translate(left = dx, top = dy) {
                            drawLayer(backdrop.layer)
                        }
                    }
            )
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(resolvedTintColor.copy(alpha = (resolvedTintAlpha + 0.18f).coerceAtMost(0.86f)))
                )
            }
        } else {
            val fallbackAlpha = if (activeArt.isLight) 0.88f else (resolvedTintAlpha + 0.32f).coerceIn(0.30f, 0.62f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(resolvedTintColor.copy(alpha = fallbackAlpha))
            )
        }

        val rimBase = activeArt.rimColor
        val strokeScale = activeArt.borderWeightScale
        val isLightMode = activeArt.isLight
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val strokePx = (0.68f * strokeScale).dp.toPx()
                    val r = CornerRadius(cornerPx, cornerPx)
                    val rimBrush = if (isLightMode) {
                        Brush.linearGradient(
                            0.00f to rimBase.copy(alpha = (0.32f * borderBoost).coerceAtMost(0.75f)),
                            0.50f to rimBase.copy(alpha = (0.14f * borderBoost).coerceAtMost(0.42f)),
                            1.00f to rimBase.copy(alpha = (0.26f * borderBoost).coerceAtMost(0.65f)),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    } else {
                        Brush.linearGradient(
                            0.00f to rimBase.copy(alpha = (0.86f * borderBoost).coerceAtMost(0.98f)),
                            0.13f to rimBase.copy(alpha = (0.16f * borderBoost).coerceAtMost(0.42f)),
                            0.50f to rimBase.copy(alpha = (0.04f * borderBoost).coerceAtMost(0.16f)),
                            0.87f to rimBase.copy(alpha = (0.14f * borderBoost).coerceAtMost(0.38f)),
                            1.00f to rimBase.copy(alpha = (0.60f * borderBoost).coerceAtMost(0.92f)),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    }
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(
                            (size.width - strokePx).coerceAtLeast(1f),
                            (size.height - strokePx).coerceAtLeast(1f)
                        ),
                        cornerRadius = r,
                        style = Stroke(width = strokePx)
                    )
                }
        )

        content()
    }
}

@Composable
fun Modifier.tactileGlassClickable(
    enabled: Boolean = true,
    isParentScrollingProvider: (() -> Boolean)? = null,
    parentScrollOffsetProvider: (() -> Float)? = null,
    pressScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glassPressScale"
    )

    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(enabled, onClick) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed || isParentScrollingProvider?.invoke() == true) {
                    pressed = false
                    return@awaitEachGesture
                }

                val startScrollPx = parentScrollOffsetProvider?.invoke() ?: 0f
                val startPos = down.position
                val slop = viewConfiguration.touchSlop
                pressed = true
                var cleanUp = false

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val ch = event.changes.firstOrNull { it.id == down.id }
                    if (ch == null) {
                        cleanUp = false
                        break
                    }
                    val curScrollPx = parentScrollOffsetProvider?.invoke() ?: startScrollPx
                    val dist = hypot(ch.position.x - startPos.x, ch.position.y - startPos.y)

                    if (ch.isConsumed || abs(curScrollPx - startScrollPx) > 2.5f || dist > slop) {
                        cleanUp = false
                        break
                    }
                    if (ch.changedToUp()) {
                        cleanUp = true
                        break
                    }
                    if (!ch.pressed) {
                        cleanUp = false
                        break
                    }
                }

                pressed = false
                if (cleanUp) {
                    onClick()
                }
            }
        }
}

/**
 * Procedural Art-Historical Spatial Canvas adapting to all 9 ArtStyleModes.
 */
@Composable
fun Ios26SpatialBackground(modifier: Modifier = Modifier) {
    val art = LocalArtTheme.current
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(art.canvasBg)

        when (art.mode) {
            ArtStyleMode.OBSIDIAN_CRYSTAL -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x12F8FAFC), Color(0x06CBD5E1), Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.04f),
                        radius = w * 0.92f
                    ),
                    center = Offset(w * 0.22f, h * 0.04f),
                    radius = w * 0.92f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x0CE2E8F0), Color.Transparent),
                        center = Offset(w * 0.85f, h * 0.78f),
                        radius = w * 0.75f
                    ),
                    center = Offset(w * 0.85f, h * 0.78f),
                    radius = w * 0.75f
                )
            }

            ArtStyleMode.RADIANT_WHITE -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color.Transparent),
                        center = Offset(w * 0.5f, 0f),
                        radius = w * 1.1f
                    ),
                    center = Offset(w * 0.5f, 0f),
                    radius = w * 1.1f
                )
            }

            ArtStyleMode.SOCIALIST_REALISM -> {
                // 红方：克制温润的建筑洞石漫反射 + 极淡矿物朱砂方构晕染（零舞台化放射线，自然契合液态玻璃边缘折射）
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x66FFFFFF), Color.Transparent),
                        center = Offset(w * 0.18f, h * 0.05f),
                        radius = w * 0.95f
                    ),
                    center = Offset(w * 0.18f, h * 0.05f),
                    radius = w * 0.95f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x14B81D18), Color(0x05B81D18), Color.Transparent),
                        center = Offset(w * 0.84f, h * 0.10f),
                        radius = w * 0.72f
                    ),
                    center = Offset(w * 0.84f, h * 0.10f),
                    radius = w * 0.72f
                )
                val sqSize = w * 0.28f
                drawRect(
                    color = Color(0x09B81D18),
                    topLeft = Offset(w - sqSize - 16.dp.toPx(), 18.dp.toPx()),
                    size = Size(sqSize, sqSize)
                )
                drawLine(
                    color = Color(0x14B81D18),
                    start = Offset(0f, h * 0.14f),
                    end = Offset(w, h * 0.14f),
                    strokeWidth = 0.6.dp.toPx()
                )
            }

            ArtStyleMode.SWISS_INTERNATIONAL -> {
                // Josef Müller-Brockmann modular typographic column & baseline hairlines
                val gridCol = Color(0x120D0D0D)
                val cols = 6
                val colW = w / cols
                for (c in 1 until cols) {
                    drawLine(gridCol, Offset(c * colW, 0f), Offset(c * colW, h), strokeWidth = 0.6.dp.toPx())
                }
                val stepY = 72.dp.toPx().coerceAtLeast(24f)
                var y = stepY
                while (y < h) {
                    drawLine(gridCol, Offset(0f, y), Offset(w, y), strokeWidth = 0.6.dp.toPx())
                    y += stepY
                }
            }

            ArtStyleMode.GENTLE_EYECARE -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x143E6B50), Color.Transparent),
                        center = Offset(w * 0.8f, h * 0.12f),
                        radius = w * 0.85f
                    ),
                    center = Offset(w * 0.8f, h * 0.12f),
                    radius = w * 0.85f
                )
            }

            ArtStyleMode.HUB_STYLE -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x14FF9900), Color.Transparent),
                        center = Offset(w * 0.5f, 0f),
                        radius = w * 0.9f
                    ),
                    center = Offset(w * 0.5f, 0f),
                    radius = w * 0.9f
                )
            }

            ArtStyleMode.CONSTRUCTIVISM -> {
                // 黑方：克制的暗碳正交建筑基准线与低透朱红方印（与「红方」形成深浅对称）
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x14D9251D), Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.10f),
                        radius = w * 0.70f
                    ),
                    center = Offset(w * 0.82f, h * 0.10f),
                    radius = w * 0.70f
                )
                val sqSize = w * 0.26f
                drawRect(
                    color = Color(0x12D9251D),
                    topLeft = Offset(w - sqSize - 16.dp.toPx(), 18.dp.toPx()),
                    size = Size(sqSize, sqSize)
                )
                drawLine(
                    color = Color(0x16EFE9DC),
                    start = Offset(0f, h * 0.14f),
                    end = Offset(w, h * 0.14f),
                    strokeWidth = 0.6.dp.toPx()
                )
                drawLine(
                    color = Color(0x12EFE9DC),
                    start = Offset(w * 0.72f, 0f),
                    end = Offset(w * 0.72f, h),
                    strokeWidth = 0.6.dp.toPx()
                )
            }

            ArtStyleMode.MUTED_ASH -> {
                // Intentionally flat, zero-glare darkroom neutral calibration field
            }

            ArtStyleMode.REFLECTION -> {
                // Silvered dark horizon line + subtle inverted water-mirror ripple bands
                val horizonY = h * 0.38f
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0x2ECBD5E1), Color.Transparent)
                    ),
                    start = Offset(0f, horizonY),
                    end = Offset(w, horizonY),
                    strokeWidth = 0.8.dp.toPx()
                )
                for (k in 1..5) {
                    val ry = horizonY + k * k * 14.dp.toPx()
                    if (ry < h) {
                        val span = w * (0.35f - k * 0.045f).coerceAtLeast(0.08f)
                        drawLine(
                            color = Color(0x1494A3B8),
                            start = Offset(w * 0.5f - span, ry),
                            end = Offset(w * 0.5f + span, ry),
                            strokeWidth = 0.7.dp.toPx()
                        )
                    }
                }
            }
        }
    }
}
