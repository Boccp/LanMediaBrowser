package com.lanmediabrowser.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.data.model.DurationFilter
import com.lanmediabrowser.data.model.FilterState
import com.lanmediabrowser.data.model.LongTermBrowserSettings
import com.lanmediabrowser.data.model.MediaTypeFilter
import com.lanmediabrowser.data.model.OrientationFilter
import com.lanmediabrowser.data.model.PlaybackEndMode
import com.lanmediabrowser.data.model.SearchMode
import com.lanmediabrowser.data.model.SortField
import com.lanmediabrowser.data.model.ViewMode
import com.lanmediabrowser.data.model.WatchStateFilter
import com.lanmediabrowser.ui.glass.ArtStyleSwatchCard
import com.lanmediabrowser.ui.glass.LiquidGlassSurface
import com.lanmediabrowser.ui.glass.RefractiveFilterCapsule
import com.lanmediabrowser.ui.glass.SpatialChoicePill
import com.lanmediabrowser.ui.glass.SpatialModalSheet
import com.lanmediabrowser.ui.glass.SpatialToggleSwitch
import com.lanmediabrowser.ui.glass.obsidianSpecularCard
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.GlassTextStyle
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun SearchAndFuzzyFilterHeader(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchMode: SearchMode,
    onToggleSearchMode: () -> Unit,
    searchRecursive: Boolean,
    onToggleRecursive: () -> Unit,
    fuzzyFilterExpanded: Boolean,
    onToggleFuzzyFilterExpanded: () -> Unit,
    filterState: FilterState,
    currentViewMode: ViewMode,
    onCycleViewModeSheet: () -> Unit,
    onFuzzyFilterChange: (String) -> Unit,
    onOpenStructuredFilterSheet: () -> Unit,
    onQuickMediaTypeSelect: (MediaTypeFilter) -> Unit,
    totalResultCount: Int,
    modifier: Modifier = Modifier
) {
    val art = LocalArtTheme.current
    val inputTextStyle = GlassTextStyle.copy(color = TextPrimary, fontSize = 16.sp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        // Row 1: Liquid Glass Search Bar
        LiquidGlassSurface(
            cornerRadius = 20.dp,
            refractionThickness = 15.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(43.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(43.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = art.chromeFg.copy(alpha = 0.84f),
                    modifier = Modifier.size(17.5.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = if (searchMode == SearchMode.FUZZY) "搜索文件名或拼音" else "精确搜索文件名",
                            color = TextSecondary,
                            style = GlassTextStyle,
                            fontSize = 13.5.sp,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = inputTextStyle,
                        cursorBrush = SolidColor(art.accentPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .tactileGlassClickable { onSearchQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = "清空", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }

                HeaderMiniTogglePill(
                    text = searchMode.label,
                    active = searchMode == SearchMode.FUZZY,
                    onClick = onToggleSearchMode
                )

                Spacer(Modifier.width(5.dp))

                HeaderMiniTogglePill(
                    text = if (searchRecursive) "含子级" else "本层",
                    active = searchRecursive,
                    onClick = onToggleRecursive
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        // Row 2: Live-Refractive Liquid Glass Filter Capsules (`全部`, `仅视频`, `仅图片`, `视图`, `快筛`, `筛选`)
        val pillScroll = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp)
                .horizontalScroll(pillScroll),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(MediaTypeFilter.ALL, MediaTypeFilter.VIDEO, MediaTypeFilter.IMAGE).forEach { mt ->
                RefractiveFilterCapsule(
                    text = mt.label,
                    selected = filterState.mediaType == mt,
                    isScrolling = { pillScroll.isScrollInProgress },
                    onClick = { onQuickMediaTypeSelect(mt) }
                )
            }

            RefractiveFilterCapsule(
                text = currentViewMode.label,
                selected = false,
                isScrolling = { pillScroll.isScrollInProgress },
                onClick = onCycleViewModeSheet
            )

            RefractiveFilterCapsule(
                text = if (filterState.fuzzyFilterQuery.isNotBlank()) "快筛 · ${filterState.fuzzyFilterQuery}" else "快筛",
                selected = fuzzyFilterExpanded || filterState.fuzzyFilterQuery.isNotBlank(),
                isScrolling = { pillScroll.isScrollInProgress },
                onClick = onToggleFuzzyFilterExpanded
            )

            val structuredActive = filterState.watchState != WatchStateFilter.ALL ||
                filterState.orientation != OrientationFilter.ALL ||
                filterState.duration != DurationFilter.ALL ||
                filterState.highResOnly

            val filterIconTint = if (structuredActive && (
                    art.mode == ArtStyleMode.HUB_STYLE ||
                        art.mode == ArtStyleMode.SWISS_INTERNATIONAL ||
                        art.mode == ArtStyleMode.SOCIALIST_REALISM ||
                        art.mode == ArtStyleMode.CONSTRUCTIVISM ||
                        art.mode == ArtStyleMode.GENTLE_EYECARE ||
                        art.mode == ArtStyleMode.RADIANT_WHITE
                    )
            ) art.onAccentPrimary else art.chromeFg

            RefractiveFilterCapsule(
                text = "筛选",
                selected = structuredActive,
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.FilterAlt,
                        contentDescription = null,
                        tint = filterIconTint,
                        modifier = Modifier.size(13.dp)
                    )
                },
                isScrolling = { pillScroll.isScrollInProgress },
                onClick = onOpenStructuredFilterSheet
            )

            LiquidGlassSurface(
                cornerRadius = 99.dp,
                blurRadius = 1.0.dp,
                refractionThickness = 10.dp,
                shadowElevation = 2.dp
            ) {
                Text(
                    text = "$totalResultCount 项",
                    color = TextSecondary,
                    style = GlassTextStyle.copy(fontFeatureSettings = "tnum"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Expandable Fuzzy Filter Island
        AnimatedVisibility(visible = fuzzyFilterExpanded || filterState.fuzzyFilterQuery.isNotBlank()) {
            LiquidGlassSurface(
                cornerRadius = 18.dp,
                borderBoost = 1.08f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = art.chromeFg, modifier = Modifier.size(15.5.dp))
                        Spacer(Modifier.width(7.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (filterState.fuzzyFilterQuery.isEmpty()) {
                                Text(
                                    text = "例：未看 竖屏 4K",
                                    color = TextSecondary,
                                    style = GlassTextStyle,
                                    fontSize = 12.5.sp,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = filterState.fuzzyFilterQuery,
                                onValueChange = onFuzzyFilterChange,
                                singleLine = true,
                                textStyle = GlassTextStyle.copy(color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(art.accentPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (filterState.fuzzyFilterQuery.isNotEmpty()) {
                            HeaderMiniTogglePill(
                                text = "重置",
                                active = true,
                                onClick = { onFuzzyFilterChange("") }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    val tagScroll = rememberScrollState()
                    Row(
                        modifier = Modifier.horizontalScroll(tagScroll),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tokens = listOf("未看", "观看中", "已看完", "竖屏", "横屏", "4K", "1080P", "短视频", "长视频")
                        tokens.forEach { tag ->
                            val active = filterState.fuzzyFilterQuery.contains(tag, ignoreCase = true)
                            SpatialChoicePill(
                                text = tag,
                                selected = active,
                                isScrolling = { tagScroll.isScrollInProgress },
                                onClick = {
                                    val cur = filterState.fuzzyFilterQuery.trim()
                                    val next = if (active) {
                                        cur.replace(tag, "", ignoreCase = true).replace("  ", " ").trim()
                                    } else {
                                        if (cur.isEmpty()) tag else "$cur $tag"
                                    }
                                    onFuzzyFilterChange(next)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderMiniTogglePill(
    text: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val art = LocalArtTheme.current
    val isHubActive = active && art.mode == ArtStyleMode.HUB_STYLE
    Box(
        modifier = Modifier
            .obsidianSpecularCard(cornerRadius = 99.dp, selected = active)
            .tactileGlassClickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = when {
                isHubActive -> art.onAccentPrimary
                active -> TextPrimary
                else -> TextSecondary
            },
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
fun SheetGlassHeader(
    title: String,
    subtitle: String? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    onClose: () -> Unit
) {
    val art = LocalArtTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = TextMuted, fontSize = 11.5.sp)
            }
        }
        trailingAction?.invoke()
        Box(
            modifier = Modifier
                .size(42.dp)
                .tactileGlassClickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(29.dp)
                    .obsidianSpecularCard(cornerRadius = 99.dp, selected = false),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = art.chromeFg, modifier = Modifier.size(15.5.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StructuredFilterAndSortSheet(
    filterState: FilterState,
    settings: LongTermBrowserSettings,
    onUpdateFilter: (FilterState) -> Unit,
    onUpdateSort: (SortField, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetScroll = rememberScrollState()
    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(sheetScroll)
                .padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            SheetGlassHeader(
                title = "筛选与排序",
                trailingAction = {
                    if (filterState.hasActiveFilter) {
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                                .tactileGlassClickable { onUpdateFilter(FilterState()) }
                                .padding(horizontal = 11.dp, vertical = 5.5.dp)
                        ) {
                            Text("重置", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                },
                onClose = onDismiss
            )

            SectionLabel("排序")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SortField.entries.forEach { sf ->
                    val sel = settings.sortField == sf
                    val arrow = if (sel) (if (settings.sortAscending) " ↑" else " ↓") else ""
                    SpatialChoicePill(
                        text = sf.label + arrow,
                        selected = sel,
                        isScrolling = { sheetScroll.isScrollInProgress },
                        onClick = {
                            val nextAsc = if (sel) !settings.sortAscending else (sf == SortField.NAME_NATURAL)
                            onUpdateSort(sf, nextAsc)
                        }
                    )
                }
            }

            SectionLabel("观看进度")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WatchStateFilter.entries.forEach { ws ->
                    SpatialChoicePill(
                        text = ws.label,
                        selected = filterState.watchState == ws,
                        isScrolling = { sheetScroll.isScrollInProgress },
                        onClick = { onUpdateFilter(filterState.copy(watchState = ws)) }
                    )
                }
            }

            SectionLabel("画幅")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrientationFilter.entries.forEach { orf ->
                    SpatialChoicePill(
                        text = orf.label,
                        selected = filterState.orientation == orf,
                        isScrolling = { sheetScroll.isScrollInProgress },
                        onClick = { onUpdateFilter(filterState.copy(orientation = orf)) }
                    )
                }
            }

            SectionLabel("时长")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DurationFilter.entries.forEach { df ->
                    SpatialChoicePill(
                        text = df.label,
                        selected = filterState.duration == df,
                        isScrolling = { sheetScroll.isScrollInProgress },
                        onClick = { onUpdateFilter(filterState.copy(duration = df)) }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .obsidianSpecularCard(cornerRadius = 16.dp, selected = filterState.highResOnly)
                    .tactileGlassClickable(isParentScrollingProvider = { sheetScroll.isScrollInProgress }) {
                        onUpdateFilter(filterState.copy(highResOnly = !filterState.highResOnly))
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "仅看 1080P 及以上",
                    color = if (filterState.highResOnly && LocalArtTheme.current.mode == ArtStyleMode.HUB_STYLE) LocalArtTheme.current.onAccentPrimary else TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(12.dp))
                SpatialToggleSwitch(
                    checked = filterState.highResOnly,
                    onCheckedChange = { onUpdateFilter(filterState.copy(highResOnly = it)) }
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ViewSettingsBottomSheet(
    settings: LongTermBrowserSettings,
    onUpdateSettings: ((LongTermBrowserSettings) -> LongTermBrowserSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val art = LocalArtTheme.current
    val sheetScroll = rememberScrollState()
    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(sheetScroll)
                .padding(horizontal = 18.dp, vertical = 4.dp)
        ) {
            SheetGlassHeader(
                title = "视图与外观",
                onClose = onDismiss
            )

            // 9 Art-Direction Visual Modes (2-column responsive swatch grid)
            SectionLabel("外观风格")
            val modes = ArtStyleMode.entries
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                for (rowIdx in modes.indices step 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val m1 = modes[rowIdx]
                        ArtStyleSwatchCard(
                            mode = m1,
                            selected = settings.artStyle == m1,
                            isScrolling = { sheetScroll.isScrollInProgress },
                            onClick = { onUpdateSettings { it.copy(artStyle = m1) } },
                            modifier = Modifier.weight(1f)
                        )
                        val m2 = modes.getOrNull(rowIdx + 1)
                        if (m2 != null) {
                            ArtStyleSwatchCard(
                                mode = m2,
                                selected = settings.artStyle == m2,
                                isScrolling = { sheetScroll.isScrollInProgress },
                                onClick = { onUpdateSettings { it.copy(artStyle = m2) } },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            SectionLabel("布局视图")
            ViewMode.entries.forEach { mode ->
                val selected = settings.viewMode == mode
                val isHubSel = selected && art.mode == ArtStyleMode.HUB_STYLE
                val rowFg = if (isHubSel) art.onAccentPrimary else TextPrimary
                val rowSub = if (isHubSel) art.onAccentPrimary.copy(alpha = 0.72f) else TextMuted

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.5.dp)
                        .obsidianSpecularCard(cornerRadius = 17.dp, selected = selected)
                        .tactileGlassClickable(
                            isParentScrollingProvider = { sheetScroll.isScrollInProgress },
                            onClick = { onUpdateSettings { it.copy(viewMode = mode) } }
                        )
                        .padding(horizontal = 13.dp, vertical = 10.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewModeStructureGlyph(mode = mode, active = selected, overrideFg = if (isHubSel) art.onAccentPrimary else null)
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.label,
                            color = rowFg,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(text = mode.desc, color = rowSub, fontSize = 11.sp)
                    }
                }
            }

            if (settings.viewMode == ViewMode.ASYMMETRIC_TWO_PANE) {
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .obsidianSpecularCard(cornerRadius = 16.dp, selected = false)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    val pctLeft = ((if (settings.swapAsymmetricPanes) 1f - settings.primaryPaneRatio else settings.primaryPaneRatio) * 100).roundToInt()
                    val pctRight = 100 - pctLeft
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "双列宽比  $pctLeft% : $pctRight%",
                            color = TextPrimary,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier
                                .obsidianSpecularCard(cornerRadius = 99.dp, selected = settings.swapAsymmetricPanes)
                                .tactileGlassClickable {
                                    onUpdateSettings { it.copy(swapAsymmetricPanes = !it.swapAsymmetricPanes) }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val swapFg = if (settings.swapAsymmetricPanes && art.mode == ArtStyleMode.HUB_STYLE) art.onAccentPrimary else TextPrimary
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = swapFg, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("左右互换", color = swapFg, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Slider(
                        value = settings.primaryPaneRatio,
                        onValueChange = { r -> onUpdateSettings { it.copy(primaryPaneRatio = r) } },
                        valueRange = 0.54f..0.72f,
                        colors = SliderDefaults.colors(
                            thumbColor = art.accentPrimary,
                            activeTrackColor = art.accentPrimary,
                            inactiveTrackColor = art.rimColor.copy(alpha = 0.18f)
                        )
                    )
                }
            }

            SectionLabel("视频播完后")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlaybackEndMode.entries.forEach { pem ->
                    SpatialChoicePill(
                        text = pem.label,
                        selected = settings.playbackEndMode == pem,
                        isScrolling = { sheetScroll.isScrollInProgress },
                        onClick = { onUpdateSettings { it.copy(playbackEndMode = pem) } }
                    )
                }
            }

            if (settings.viewMode == ViewMode.ASYMMETRIC_TWO_PANE) {
                SectionLabel("文件名行数")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3).forEach { lines ->
                        SpatialChoicePill(
                            text = "$lines 行",
                            selected = settings.filenameMaxLines == lines,
                            isScrolling = { sheetScroll.isScrollInProgress },
                            onClick = { onUpdateSettings { it.copy(filenameMaxLines = lines) } }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .obsidianSpecularCard(cornerRadius = 16.dp, selected = false)
                    .tactileGlassClickable(isParentScrollingProvider = { sheetScroll.isScrollInProgress }) {
                        onUpdateSettings { it.copy(previewAudioMuted = !it.previewAudioMuted) }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("长按预览时静音", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(12.dp))
                SpatialToggleSwitch(
                    checked = settings.previewAudioMuted,
                    onCheckedChange = { m -> onUpdateSettings { it.copy(previewAudioMuted = m) } }
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ViewModeStructureGlyph(
    mode: ViewMode,
    active: Boolean,
    overrideFg: Color? = null
) {
    val art = LocalArtTheme.current
    val baseFg = overrideFg ?: art.chromeFg
    val fg = if (active) baseFg else baseFg.copy(alpha = 0.50f)
    val watchCol = art.watchFull
    val cs = art.cornerScale

    Canvas(
        modifier = Modifier
            .width(36.dp)
            .height(28.dp)
    ) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(2.5.dp.toPx() * cs, 2.5.dp.toPx() * cs)
        when (mode) {
            ViewMode.ASYMMETRIC_TWO_PANE -> {
                val lw = w * 0.58f
                val rw = w * 0.34f
                val rx = w - rw
                drawRoundRect(fg, Offset(0f, 0f), Size(lw, h * 0.62f), r)
                drawRoundRect(fg.copy(alpha = fg.alpha * 0.65f), Offset(0f, h * 0.70f), Size(lw, h * 0.30f), r)
                drawRoundRect(fg.copy(alpha = fg.alpha * 0.75f), Offset(rx, 0f), Size(rw, h * 0.42f), r)
                drawRoundRect(fg, Offset(rx, h * 0.50f), Size(rw, h * 0.50f), r)
            }
            ViewMode.SEAMLESS_WALL -> {
                val cols = 4
                val rows = 3
                val gap = 1.5.dp.toPx()
                val cw = (w - gap * (cols - 1)) / cols
                val ch = (h - gap * (rows - 1)) / rows
                for (ry in 0 until rows) {
                    for (cx in 0 until cols) {
                        drawRect(fg, Offset(cx * (cw + gap), ry * (ch + gap)), Size(cw, ch))
                    }
                }
            }
            ViewMode.IMMERSIVE_FEED -> {
                drawRoundRect(fg, Offset(0f, 0f), Size(w, h * 0.78f), r)
                drawRoundRect(fg.copy(alpha = fg.alpha * 0.45f), Offset(0f, h * 0.86f), Size(w, h * 0.14f), r)
            }
            ViewMode.DETAILED_INSPECTOR -> {
                for (row in 0..1) {
                    val y = row * (h * 0.54f)
                    val rh = h * 0.42f
                    drawRoundRect(fg, Offset(0f, y), Size(w * 0.34f, rh), r)
                    drawRoundRect(fg.copy(alpha = fg.alpha * 0.8f), Offset(w * 0.42f, y + rh * 0.15f), Size(w * 0.58f, rh * 0.28f), r)
                    drawRoundRect(fg.copy(alpha = fg.alpha * 0.45f), Offset(w * 0.42f, y + rh * 0.62f), Size(w * 0.42f, rh * 0.22f), r)
                }
            }
            ViewMode.MINIMAL_COLOR_BLOCKS -> {
                val cols = 4
                val rows = 3
                val gap = 2.dp.toPx()
                val cw = (w - gap * (cols - 1)) / cols
                val ch = (h - gap * (rows - 1)) / rows
                for (ry in 0 until rows) {
                    for (cx in 0 until cols) {
                        val ox = cx * (cw + gap)
                        val oy = ry * (ch + gap)
                        val isWatchedSample = (cx + ry) % 3 == 0
                        drawRoundRect(if (isWatchedSample) watchCol else fg.copy(alpha = 0.38f), Offset(ox, oy), Size(cw, ch), r)
                        drawCircle(Color.White, radius = 1.2.dp.toPx(), center = Offset(ox + cw / 2f, oy + ch / 2f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TextMuted,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 13.dp, bottom = 7.dp)
    )
}
