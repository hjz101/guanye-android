package com.novelreader.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.novelreader.app.core.reader.media.ShortDramaPlaybackController
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay

/**
 * Phase 3 Short-Drama Player Screen backed by Media3 ExoPlayer, live SRT/VTT/ASS subtitle overlay,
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
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top Liquid Glass controls
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回") {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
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
                    maxLines = 1
                )
            }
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
                Text("${String.format("%.2gx", state.playbackSpeed)}", color = palette.inkPrimary, fontSize = 12.sp)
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
                onClick = { showEpisodeDrawer = !showEpisodeDrawer },
                palette = palette,
                contentDescription = "选集"
            ) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, tint = palette.inkPrimary)
            }
        }

        // Live SRT/VTT/ASS subtitle overlay
        val subtitle = state.activeSubtitleText
        if (!subtitle.isNullOrBlank()) {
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
                Text("选集 (${state.episodes.size} 集)", color = palette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
