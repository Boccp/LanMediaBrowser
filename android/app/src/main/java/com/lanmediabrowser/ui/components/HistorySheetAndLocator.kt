package com.lanmediabrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lanmediabrowser.data.model.ArtStyleMode
import com.lanmediabrowser.data.model.HistoryFolderEntry
import com.lanmediabrowser.data.model.HistoryMediaEntry
import com.lanmediabrowser.data.model.WatchProgress
import com.lanmediabrowser.ui.glass.SpatialModalSheet
import com.lanmediabrowser.ui.glass.SpatialSegmentedControl
import com.lanmediabrowser.ui.glass.obsidianSpecularCard
import com.lanmediabrowser.ui.glass.tactileGlassClickable
import com.lanmediabrowser.ui.theme.Formatters
import com.lanmediabrowser.ui.theme.LocalArtTheme
import com.lanmediabrowser.ui.theme.TextMuted
import com.lanmediabrowser.ui.theme.TextPrimary
import com.lanmediabrowser.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryBottomSheet(
    mediaHistory: List<HistoryMediaEntry>,
    folderHistory: List<HistoryFolderEntry>,
    thumbUrlProvider: (String) -> String,
    onResumeMedia: (HistoryMediaEntry) -> Unit,
    onLocateMediaInGrid: (folderPath: String, mediaId: String) -> Unit,
    onOpenHistoryFolder: (folderPath: String, anchorId: String) -> Unit,
    onRemoveMediaHistory: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val art = LocalArtTheme.current
    var selectedTab by remember { mutableIntStateOf(0) }

    SpatialModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
        ) {
            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) {
                SheetGlassHeader(
                    title = "浏览历史",
                    trailingAction = {
                        if (mediaHistory.isNotEmpty() || folderHistory.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .obsidianSpecularCard(cornerRadius = 99.dp, selected = false)
                                    .tactileGlassClickable(onClick = onClearAllHistory)
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text("清空", color = TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    },
                    onClose = onDismiss
                )
            }

            SpatialSegmentedControl(
                options = listOf("最近观看 (${mediaHistory.size})", "文件夹足迹 (${folderHistory.size})"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )

            if (selectedTab == 0) {
                if (mediaHistory.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("还没有观看记录", color = TextMuted, fontSize = 13.5.sp)
                    }
                } else {
                    val listState = rememberLazyListState()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(mediaHistory, key = { it.id }) { entry ->
                            HistoryMediaCard(
                                entry = entry,
                                thumbUrl = thumbUrlProvider(entry.id),
                                isScrolling = { listState.isScrollInProgress },
                                onResume = { onResumeMedia(entry) },
                                onLocate = {
                                    if (entry.parentPath.isNotBlank()) {
                                        onLocateMediaInGrid(entry.parentPath, entry.id)
                                    }
                                },
                                onDelete = { onRemoveMediaHistory(entry.id) }
                            )
                        }
                    }
                }
            } else {
                if (folderHistory.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("还没有文件夹足迹", color = TextMuted, fontSize = 13.5.sp)
                    }
                } else {
                    val fState = rememberLazyListState()
                    val badgeFg = if (art.mode == ArtStyleMode.HUB_STYLE) art.onAccentPrimary else TextPrimary
                    LazyColumn(
                        state = fState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(folderHistory, key = { it.path }) { fp ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .obsidianSpecularCard(cornerRadius = 17.dp, selected = false)
                                    .tactileGlassClickable(
                                        isParentScrollingProvider = { fState.isScrollInProgress },
                                        onClick = { onOpenHistoryFolder(fp.path, fp.anchorMediaId) }
                                    )
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .obsidianSpecularCard(cornerRadius = 11.dp, selected = false),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = art.chromeFg.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(fp.name, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fp.path, color = TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (fp.anchorMediaName.isNotBlank()) {
                                        Text("上次看到 · ${fp.anchorMediaName}", color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(Formatters.formatRelativeTime(fp.updatedMs), color = TextMuted, fontSize = 10.sp)
                                    Spacer(Modifier.height(5.dp))
                                    Row(
                                        modifier = Modifier
                                            .obsidianSpecularCard(cornerRadius = 99.dp, selected = true)
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = badgeFg, modifier = Modifier.size(11.5.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("定位", color = badgeFg, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMediaCard(
    entry: HistoryMediaEntry,
    thumbUrl: String,
    isScrolling: () -> Boolean,
    onResume: () -> Unit,
    onLocate: () -> Unit,
    onDelete: () -> Unit
) {
    val art = LocalArtTheme.current
    val wp = remember(entry) {
        WatchProgress(
            lastPosMs = entry.lastPosMs,
            watchedRatio = entry.watchedRatio,
            updatedMs = entry.updatedMs,
            intervals = entry.intervals
        )
    }
    val lastPosRatio = if (entry.kind == "video" && entry.durationMs > 0L) {
        (entry.lastPosMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else entry.watchedRatio.coerceIn(0f, 1f)
    val thumbR = (11f * art.cornerScale).coerceAtLeast(0f).dp
    val badgeFg = if (art.mode == ArtStyleMode.HUB_STYLE) art.onAccentPrimary else TextPrimary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .obsidianSpecularCard(cornerRadius = 17.dp, selected = false)
            .tactileGlassClickable(
                isParentScrollingProvider = isScrolling,
                onClick = onResume
            )
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(108.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(thumbR))
                .background(Color(0xFF07090D))
        ) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (entry.kind == "video") {
                DiscontinuousProgressBar(
                    watch = wp,
                    durationMs = entry.durationMs.coerceAtLeast(1L),
                    barHeight = 3.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WatchCompletionGlyph(
                    watchedRatio = entry.watchedRatio,
                    lastPosRatio = lastPosRatio,
                    glyphSize = 11.dp
                )
                Text(
                    text = entry.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = entry.parentPath,
                color = TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry.kind == "video") {
                    val pct = (entry.watchedRatio * 100).toInt()
                    Text(
                        text = "$pct% · ${Formatters.formatDuration(entry.lastPosMs)}",
                        color = TextSecondary,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        fontSize = 11.sp
                    )
                } else {
                    Text("图片", color = TextSecondary, fontSize = 11.sp)
                }
                Text(Formatters.formatRelativeTime(entry.updatedMs), color = TextMuted, fontSize = 10.sp)
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier
                    .obsidianSpecularCard(cornerRadius = 99.dp, selected = true)
                    .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onLocate)
                    .padding(horizontal = 9.5.dp, vertical = 4.5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "定位", tint = badgeFg, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("定位", color = badgeFg, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onResume),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "打开", tint = art.chromeFg, modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .tactileGlassClickable(isParentScrollingProvider = isScrolling, onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "移除", tint = TextMuted, modifier = Modifier.size(15.5.dp))
                }
            }
        }
    }
}
