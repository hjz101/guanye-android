package com.novelreader.app.feature.bookshelf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.math.roundToInt

/**
 * Collapsible floating Liquid Glass progress capsule for Bookshelf Update Radar.
 * Displays active / succeeded / failed / cancelled counts, Cancel button, and
 * "自动预缓存最新章" toggle.
 */
@Composable
fun BookshelfRadarProgressCapsule(
    state: BookshelfRadarUiState,
    onToggleCollapsed: () -> Unit,
    onCancelRadar: () -> Unit,
    onToggleAutoPrecache: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    if (!state.isVisible) return

    val cardShape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette = palette, shape = cardShape, interactive = true)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp)
                .clickable(onClick = onToggleCollapsed),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (state.isRunning) {
                        "追更雷达 ${state.completedCount}/${state.totalCount}"
                    } else {
                        state.lastMessage ?: "追更雷达已完成"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "活跃 ${state.activeCount} · 成功 ${state.succeededCount} · 失败 ${state.failedCount} · 取消 ${state.cancelledCount}",
                    fontSize = 11.sp,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (state.isRunning) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(CapsuleShape)
                        .clickable(onClick = onCancelRadar)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "取消",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.destructiveInk
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CapsuleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭追更提示",
                        tint = palette.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Icon(
                imageVector = if (state.isCollapsed) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (state.isCollapsed) "展开追更详情" else "收起追更详情",
                tint = palette.inkMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = !state.isCollapsed,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.totalCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CapsuleShape)
                            .background(palette.cardBorder)
                    ) {
                        if (state.progressFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(state.progressFraction)
                                    .height(4.dp)
                                    .clip(CapsuleShape)
                                    .background(palette.accent)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "自动预缓存最新章",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "发现新章时在 30s 预算内预拉取正文",
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                    }
                    Switch(
                        checked = state.autoPrecacheLatestChapter,
                        onCheckedChange = { onToggleAutoPrecache() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.primaryButtonFg,
                            checkedTrackColor = palette.accent,
                            uncheckedThumbColor = palette.inkMuted,
                            uncheckedTrackColor = palette.cardBorder
                        )
                    )
                }
            }
        }
    }
}

/**
 * Offline Download Center sheet displaying active, queued, paused, and completed download tasks
 * with pause / resume / cancel controls (`>= 44dp` tap targets).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineDownloadCenterSheet(
    state: OfflineDownloadCenterUiState,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        contentColor = palette.inkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "离线下载中心",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "进行中 ${state.activeTasks.size} · 已结束 ${state.finishedTasks.size}",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.finishedTasks.isNotEmpty()) {
                        LiquidGlassCapsuleButton(onClick = onClearFinished, palette = palette) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("清理已完成", fontSize = 12.sp)
                        }
                    }
                    LiquidGlassIconOrb(
                        onClick = onDismiss,
                        palette = palette,
                        contentDescription = "关闭离线下载中心"
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (state.tasks.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "暂无离线缓存任务",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "可在阅读器菜单点击「缓存剩余章节」加入队列。",
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.tasks, key = { it.id }) { task ->
                        OfflineDownloadTaskRow(
                            task = task,
                            palette = palette,
                            onPause = { onPauseTask(task.id) },
                            onResume = { onResumeTask(task.id) },
                            onCancel = { onCancelTask(task.id) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OfflineDownloadTaskRow(
    task: OfflineDownloadTaskUi,
    palette: AppSkinPalette,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val pct = (task.progressFraction * 100f).roundToInt()
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.bookTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${task.status.displayName} · ${task.completedChapters}/${task.totalChapters} 章 ($pct%)",
                        fontSize = 12.sp,
                        color = if (task.status == OfflineDownloadTaskStatus.FAILED) {
                            palette.destructiveInk
                        } else {
                            palette.inkSecondary
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (task.status) {
                        OfflineDownloadTaskStatus.RUNNING,
                        OfflineDownloadTaskStatus.QUEUED -> {
                            LiquidGlassCapsuleButton(onClick = onPause, palette = palette) {
                                Text("暂停", fontSize = 12.sp)
                            }
                            LiquidGlassIconOrb(
                                onClick = onCancel,
                                palette = palette,
                                contentDescription = "取消下载 ${task.bookTitle}"
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        OfflineDownloadTaskStatus.PAUSED,
                        OfflineDownloadTaskStatus.FAILED -> {
                            LiquidGlassIconOrb(
                                onClick = onResume,
                                palette = palette,
                                contentDescription = "继续下载 ${task.bookTitle}"
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            LiquidGlassIconOrb(
                                onClick = onCancel,
                                palette = palette,
                                contentDescription = "取消下载 ${task.bookTitle}"
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        OfflineDownloadTaskStatus.COMPLETED,
                        OfflineDownloadTaskStatus.CANCELLED -> Unit
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CapsuleShape)
                    .background(palette.cardBorder)
            ) {
                if (task.progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(task.progressFraction)
                            .height(4.dp)
                            .clip(CapsuleShape)
                            .background(palette.accent)
                    )
                }
            }

            task.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = err,
                    fontSize = 11.sp,
                    color = palette.destructiveInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * LAN Wi-Fi Transfer sheet showing server URL, pairing token, start/stop toggle,
 * and received files log (supports iOS <-> Android & browser transfer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WiFiTransferSheet(
    state: WiFiTransferUiState,
    onToggleServer: () -> Unit,
    onClearLog: () -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        contentColor = palette.inkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "局域网 Wi-Fi 传书",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "支持 TXT / EPUB / PDF / CBZ / .qtheme / .guanyebackup",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }
                LiquidGlassIconOrb(
                    onClick = onDismiss,
                    palette = palette,
                    contentDescription = "关闭 Wi-Fi 传书"
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (state.isRunning) "服务运行中" else "服务已关闭",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.isRunning) palette.accent else palette.inkPrimary
                        )
                        LiquidGlassProminentButton(onClick = onToggleServer, palette = palette) {
                            Text(if (state.isRunning) "停止服务" else "开启传书服务")
                        }
                    }

                    if (state.isRunning && !state.lanUrl.isNullOrBlank()) {
                        HorizontalDivider(color = palette.cardBorder)
                        Text(
                            text = "访问地址：${state.lanUrl}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary
                        )
                        state.accessToken?.takeIf { it.isNotBlank() }?.let { token ->
                            Text(
                                text = "会话令牌：$token",
                                fontSize = 12.sp,
                                color = palette.accent
                            )
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.inkSecondary)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已接收文件 (${state.receivedFiles.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkSecondary
                )
                if (state.receivedFiles.isNotEmpty()) {
                    LiquidGlassCapsuleButton(onClick = onClearLog, palette = palette) {
                        Text("清空记录", fontSize = 12.sp)
                    }
                }
            }

            if (state.receivedFiles.isEmpty()) {
                Text(
                    text = "等待接收局域网上传的文件...",
                    fontSize = 12.sp,
                    color = palette.inkMuted,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.receivedFiles, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.groupedCanvas)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatByteCount(item.byteCount)} · ${item.statusText}",
                                    fontSize = 11.sp,
                                    color = palette.inkSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatByteCount(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
