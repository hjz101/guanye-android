package com.novelreader.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.novelreader.app.core.reader.DramaDanmakuItem
import com.novelreader.app.core.reader.VideoAudioOnlyAndDanmaku
import com.novelreader.app.core.reader.VideoHighlightMarker
import com.novelreader.app.core.reader.media.ShortDramaPlaybackController
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Short-Drama Player Screen backed by Media3 ExoPlayer, live SRT/VTT/ASS subtitle overlay,
 * screen-off audio-only mode, highlight markers (高能时刻打点), timed danmaku overlay (时间轴弹幕),
 * episode selector drawer, and playback speed controls.
 */
@Composable
fun ShortDramaPlayerScreen(
    controller: ShortDramaPlaybackController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    HideMainDockEffect(active = true)

    val context = LocalContext.current
    val state by controller.state.collectAsState()
    var showEpisodeDrawer by remember { mutableStateOf(false) }
    var showMarkersDrawer by remember { mutableStateOf(false) }
    var audioOnlyEnabled by remember { mutableStateOf(false) }
    var danmakuEnabled by remember { mutableStateOf(false) }
    var danmakuInput by remember { mutableStateOf("") }
    var highlightMarkers by remember { mutableStateOf<List<VideoHighlightMarker>>(emptyList()) }
    var danmakuItems by remember { mutableStateOf<List<DramaDanmakuItem>>(emptyList()) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(state.currentEpisode?.videoUrl) {
        val url = state.currentEpisode?.videoUrl.orEmpty()
        if (url.isNotBlank()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(url))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(state.playbackSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(state.playbackSpeed)
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(250L)
            val posSec = exoPlayer.currentPosition.coerceAtLeast(0L) / 1000.0
            val durSec = exoPlayer.duration.coerceAtLeast(0L) / 1000.0
            controller.updatePosition(posSec, durSec)
        }
    }

    val episodeDanmaku = remember(danmakuItems, state.currentEpisodeIndex) {
        danmakuItems.filter { it.episodeIndex == state.currentEpisodeIndex }
    }
    val activeDanmakuTracks = remember(episodeDanmaku, state.positionSeconds, danmakuEnabled) {
        if (danmakuEnabled) {
            VideoAudioOnlyAndDanmaku.activeDanmakuTracks(
                items = episodeDanmaku,
                currentTimeSeconds = state.positionSeconds
            )
        } else {
            emptyList()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasTop)
    ) {
        if (state.currentEpisode?.videoUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = state.currentEpisode?.title ?: "暂无可播放短剧剧集",
                    color = palette.inkSecondary,
                    fontSize = 15.sp
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = !audioOnlyEnabled
                    }
                },
                update = { view ->
                    view.useController = !audioOnlyEnabled
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Screen-off Audio-Only listening shield (keeps ExoPlayer audio running while dimming screen)
        if (audioOnlyEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.canvasTop.copy(alpha = 0.96f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "息屏听剧模式 · 音频播放中",
                        color = palette.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = state.currentEpisode?.title ?: "第 ${state.currentEpisodeIndex + 1} 集",
                        color = palette.inkSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassCapsuleButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            palette = palette
                        ) {
                            Icon(
                                imageVector = if (exoPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = palette.accent
                            )
                            Text(if (exoPlayer.isPlaying) "暂停" else "播放", color = palette.inkPrimary, fontSize = 13.sp)
                        }
                        LiquidGlassCapsuleButton(
                            onClick = { audioOnlyEnabled = false },
                            palette = palette
                        ) {
                            Text("恢复画面", color = palette.accent, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // Timed Danmaku Overlay (时间轴弹幕)
        if (danmakuEnabled && !audioOnlyEnabled && activeDanmakuTracks.isNotEmpty()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 64.dp)
                    .heightIn(min = 140.dp, max = 168.dp)
            ) {
                val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                activeDanmakuTracks.forEach { track ->
                    val x = ((1.0 - track.progress) * widthPx).roundToInt() - 80
                    val y = track.lane * 36
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(x, y) }
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardElevated.copy(alpha = 0.78f))
                            .border(1.dp, palette.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = track.item.text,
                            color = palette.inkPrimary,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Top Liquid Glass controls
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回") {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = state.seriesTitle.ifEmpty { "短剧播放器" },
                    color = palette.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.currentEpisode?.title ?: "第 ${state.currentEpisodeIndex + 1} 集",
                    color = palette.inkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            LiquidGlassIconOrb(
                onClick = { audioOnlyEnabled = !audioOnlyEnabled },
                palette = palette,
                tint = if (audioOnlyEnabled) palette.accent.copy(alpha = 0.22f) else null,
                contentDescription = "息屏听剧模式"
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = if (audioOnlyEnabled) palette.accent else palette.inkPrimary)
            }
            LiquidGlassIconOrb(
                onClick = { danmakuEnabled = !danmakuEnabled },
                palette = palette,
                tint = if (danmakuEnabled) palette.accent.copy(alpha = 0.22f) else null,
                contentDescription = "弹幕开关"
            ) {
                Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, tint = if (danmakuEnabled) palette.accent else palette.inkPrimary)
            }
            LiquidGlassIconOrb(
                onClick = {
                    showMarkersDrawer = !showMarkersDrawer
                    if (showMarkersDrawer) showEpisodeDrawer = false
                },
                palette = palette,
                tint = if (showMarkersDrawer) palette.accent.copy(alpha = 0.22f) else null,
                contentDescription = "高能打点"
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = if (showMarkersDrawer) palette.accent else palette.inkPrimary)
            }
            LiquidGlassIconOrb(
                onClick = { controller.setSubtitlesEnabled(!state.subtitlesEnabled) },
                palette = palette,
                contentDescription = "字幕开关"
            ) {
                Icon(
                    imageVector = if (state.subtitlesEnabled) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                    contentDescription = null,
                    tint = if (state.subtitlesEnabled) palette.accent else palette.inkPrimary
                )
            }
            LiquidGlassIconOrb(
                onClick = {
                    showEpisodeDrawer = !showEpisodeDrawer
                    if (showEpisodeDrawer) showMarkersDrawer = false
                },
                palette = palette,
                contentDescription = "选集"
            ) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, tint = palette.inkPrimary)
            }
        }

        // Live SRT/VTT/ASS subtitle overlay
        val subtitle = state.activeSubtitleText
        if (!subtitle.isNullOrBlank() && !audioOnlyEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardElevated.copy(alpha = 0.88f))
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = subtitle,
                    color = palette.inkPrimary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Highlight Markers & Quick Danmaku Drawer
        if (showMarkersDrawer) {
            val epMarkers = remember(highlightMarkers, state.currentEpisodeIndex) {
                highlightMarkers.filter { it.episodeIndex == state.currentEpisodeIndex }.sortedBy { it.timeSeconds }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("高能打点与弹幕 (${epMarkers.size})", color = palette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { showMarkersDrawer = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.inkPrimary)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoAudioOnlyAndDanmaku.QUICK_MARKER_PRESETS.forEach { preset ->
                        LiquidGlassCapsuleButton(
                            onClick = {
                                highlightMarkers = highlightMarkers + VideoHighlightMarker(
                                    bookId = state.bookId,
                                    episodeIndex = state.currentEpisodeIndex,
                                    timeSeconds = state.positionSeconds,
                                    label = preset
                                )
                            },
                            palette = palette
                        ) {
                            Text("+ $preset", color = palette.accent, fontSize = 12.sp)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = danmakuInput,
                        onValueChange = { danmakuInput = it },
                        label = { Text("发送本地时间轴弹幕", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassCapsuleButton(
                        onClick = {
                            val txt = danmakuInput.trim()
                            if (txt.isNotEmpty()) {
                                danmakuItems = danmakuItems + DramaDanmakuItem(
                                    seriesKey = VideoAudioOnlyAndDanmaku.seriesKey(state.seriesTitle),
                                    episodeIndex = state.currentEpisodeIndex,
                                    timeSec = state.positionSeconds,
                                    text = txt
                                )
                                danmakuEnabled = true
                                danmakuInput = ""
                            }
                        },
                        palette = palette
                    ) {
                        Text("发送", color = palette.accent, fontSize = 12.sp)
                    }
                }
                if (epMarkers.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(epMarkers, key = { it.id }) { marker ->
                            val mins = (marker.timeSeconds / 60).toInt()
                            val secs = (marker.timeSeconds % 60).toInt()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.cardSurface)
                                    .clickable {
                                        exoPlayer.seekTo((marker.timeSeconds * 1000.0).toLong())
                                        showMarkersDrawer = false
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(marker.label, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(String.format("%02d:%02d", mins, secs), color = palette.accent, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Episode selector drawer
        if (showEpisodeDrawer) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("选集 (${state.episodes.size} 集)", color = palette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    LiquidGlassCapsuleButton(
                        onClick = {
                            val nextSpeed = when {
                                state.playbackSpeed < 1.0f -> 1.0f
                                state.playbackSpeed < 1.25f -> 1.25f
                                state.playbackSpeed < 1.5f -> 1.5f
                                state.playbackSpeed < 2.0f -> 2.0f
                                else -> 0.75f
                            }
                            controller.setPlaybackSpeed(nextSpeed)
                        },
                        palette = palette
                    ) {
                        Text("倍速 ${String.format("%.2gx", state.playbackSpeed)}", color = palette.inkPrimary, fontSize = 12.sp)
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    contentPadding = PaddingValues(top = 8.dp)
                ) {
                    items(state.episodes, key = { it.index }) { ep ->
                        val selected = ep.index == state.currentEpisodeIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    controller.selectEpisode(ep.index)
                                    showEpisodeDrawer = false
                                }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = ep.title,
                                color = if (selected) palette.accent else palette.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
