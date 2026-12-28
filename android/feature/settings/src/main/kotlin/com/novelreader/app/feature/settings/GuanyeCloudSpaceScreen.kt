package com.novelreader.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class CloudSpaceSyncMode(val rawValue: String, val displayName: String, val subtitle: String) {
    INCREMENTAL_LOCAL_WINS(
        rawValue = "incrementalLocalWins",
        displayName = "增量上传（本地覆盖云端）",
        subtitle = "以本机书架、进度与笔记为基准增量更新云端，未勾选模块保持云端原样"
    ),
    MERGE_RESTORE(
        rawValue = "mergeRestore",
        displayName = "云端恢复合并",
        subtitle = "从云端拉取快照并与本机按时间戳智能合并，避免丢失两端记录"
    )
}

data class CloudSnapshotSummaryUi(
    val hasSnapshot: Boolean = false,
    val booksCount: Int = 0,
    val notesCount: Int = 0,
    val sourcesCount: Int = 0,
    val aiArchivesCount: Int = 0,
    val deviceName: String = "观页 Android",
    val payloadSizeLabel: String = ""
)

data class BackgroundBackupBannerUi(
    val isRunning: Boolean = false,
    val channelLabel: String = "观页云空间",
    val progress: Float = 0f,
    val statusText: String = ""
)

data class GuanyeCloudSpaceUiState(
    val hubUser: ThemeStoreHubUserUi? = null,
    val inviteCode: String = "",
    val syncMode: CloudSpaceSyncMode = CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS,
    val snapshot: CloudSnapshotSummaryUi = CloudSnapshotSummaryUi(),
    val backupBanner: BackgroundBackupBannerUi = BackgroundBackupBannerUi(),
    val workspaceUrl: String = "https://themes.huaiju.xyz/workspace",
    val statusBanner: String? = null,
    val errorMessage: String? = null
)

/**
 * Pure, unit-testable state holder for Guanye Cloud Space (`GuanyeCloudSpaceView.swift`).
 */
class GuanyeCloudSpaceStateHolder(
    initialState: GuanyeCloudSpaceUiState = GuanyeCloudSpaceUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<GuanyeCloudSpaceUiState> = _uiState.asStateFlow()

    fun syncState(
        hubUser: ThemeStoreHubUserUi?,
        snapshot: CloudSnapshotSummaryUi,
        backupBanner: BackgroundBackupBannerUi,
        statusBanner: String? = null,
        errorMessage: String? = null
    ) {
        _uiState.update {
            it.copy(
                hubUser = hubUser,
                snapshot = snapshot,
                backupBanner = backupBanner,
                statusBanner = statusBanner ?: it.statusBanner,
                errorMessage = errorMessage
            )
        }
    }

    fun selectSyncMode(mode: CloudSpaceSyncMode) {
        _uiState.update { it.copy(syncMode = mode) }
    }

    fun updateInviteCode(code: String) {
        _uiState.update { it.copy(inviteCode = code) }
    }

    fun markCopiedWorkspaceLink() {
        _uiState.update { it.copy(statusBanner = "已复制电脑端网页工作台链接") }
    }
}

/**
 * Guanye Cloud Space screen (`GuanyeCloudSpaceView.swift` 1:1 port):
 * - OTP email login + optional `INVITE_CODE` write gate
 * - Incremental local-overwrites-cloud upload vs restore-merge toggle
 * - Live background backup progress banner with cancel button
 * - 2×2 cloud snapshot summary grid + desktop Web Workspace link card
 */
@Composable
fun GuanyeCloudSpaceScreen(
    hubUser: ThemeStoreHubUserUi? = null,
    snapshot: CloudSnapshotSummaryUi = CloudSnapshotSummaryUi(),
    backupBanner: BackgroundBackupBannerUi = BackgroundBackupBannerUi(),
    statusBanner: String? = null,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onRequestOtpCode: (email: String) -> Unit = {},
    onVerifyOtpLogin: (email: String, code: String) -> Unit = { _, _ -> },
    onUploadIncremental: (inviteCode: String) -> Unit = {},
    onDownloadMerge: () -> Unit = {},
    onCancelBackgroundBackup: () -> Unit = {},
    onDeleteCloudSnapshot: () -> Unit = {},
    onCopyWorkspaceUrl: (String) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { GuanyeCloudSpaceStateHolder() }
    LaunchedEffect(hubUser, snapshot, backupBanner, statusBanner, errorMessage) {
        holder.syncState(hubUser, snapshot, backupBanner, statusBanner, errorMessage)
    }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    var showAuthPanel by remember { mutableStateOf(false) }
    var otpEmail by remember { mutableStateOf(hubUser?.email.orEmpty()) }
    var otpCode by remember { mutableStateOf("") }

    BackHandler {
        if (showAuthPanel) showAuthPanel = false else onBack()
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回云空间与备份") {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(
                            text = "观页云空间",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "跨端零配置同步 · 电脑网页工作台",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Background backup progress banner (persists when navigating away from Settings)
            if (state.backupBanner.isRunning) {
                item(key = "bg_backup_banner") {
                    PorcelainBentoCard(glaze = SettingsBentoGlaze.SKY_SLATE, palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${state.backupBanner.channelLabel} · 后台同步中",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                LiquidGlassCapsuleButton(onClick = onCancelBackgroundBackup, palette = palette) {
                                    Text("取消", fontSize = 11.sp)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { state.backupBanner.progress.coerceIn(0f, 1f) },
                                color = palette.accent,
                                trackColor = palette.cardBorder,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.backupBanner.statusText.isNotBlank()) {
                                Text(text = state.backupBanner.statusText, fontSize = 11.sp, color = palette.inkSecondary)
                            }
                        }
                    }
                }
            }

            // Account card
            item(key = "account_card") {
                PorcelainBentoCard(glaze = SettingsBentoGlaze.SKY_SLATE, palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = palette.accent, modifier = Modifier.size(24.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.hubUser?.displayName ?: "未登录观页云账号",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = state.hubUser?.email ?: "使用邮箱验证码登录，与主题广场、书荒广场通用账号",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                            }
                            LiquidGlassProminentButton(
                                onClick = { showAuthPanel = !showAuthPanel },
                                palette = palette
                            ) {
                                Text(if (state.hubUser == null) "登录" else "账号", fontSize = 12.sp)
                            }
                        }

                        if (showAuthPanel) {
                            HorizontalDivider(color = palette.cardBorder)
                            CloudInputField(value = otpEmail, onValueChange = { otpEmail = it }, placeholder = "邮箱地址")
                            CloudInputField(value = otpCode, onValueChange = { otpCode = it }, placeholder = "6 位邮箱 OTP 验证码")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                LiquidGlassCapsuleButton(
                                    onClick = { if (otpEmail.isNotBlank()) onRequestOtpCode(otpEmail.trim()) },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("发送验证码", fontSize = 12.sp)
                                }
                                LiquidGlassProminentButton(
                                    onClick = {
                                        if (otpEmail.isNotBlank() && otpCode.isNotBlank()) {
                                            onVerifyOtpLogin(otpEmail.trim(), otpCode.trim())
                                            showAuthPanel = false
                                        }
                                    },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("验证登录", fontSize = 12.sp)
                                }
                            }
                        }

                        CloudInputField(
                            value = state.inviteCode,
                            onValueChange = holder::updateInviteCode,
                            placeholder = "可选：INVITE_CODE 写入邀请码"
                        )
                    }
                }
            }

            // Sync Mode Toggle: Incremental Local-Wins vs Merge Restore
            item(key = "sync_mode") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "同步策略模式",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CloudSpaceSyncMode.entries.forEach { mode ->
                                val selected = state.syncMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas)
                                        .clickable { holder.selectSyncMode(mode) }
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (mode == CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS) "本地覆盖云端" else "云端恢复合并",
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) palette.accent else palette.inkPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Text(
                            text = state.syncMode.subtitle,
                            fontSize = 12.sp,
                            color = palette.inkSecondary,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            // Cloud Snapshot 2x2 Summary + Actions
            item(key = "snapshot_and_actions") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "云端快照概览",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        if (state.snapshot.hasSnapshot) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CloudStatTile("书架藏书", "${state.snapshot.booksCount} 册", Modifier.weight(1f))
                                CloudStatTile("划线笔记", "${state.snapshot.notesCount} 条", Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CloudStatTile("同步书源", "${state.snapshot.sourcesCount} 个", Modifier.weight(1f))
                                CloudStatTile("AI 档案", "${state.snapshot.aiArchivesCount} 册", Modifier.weight(1f))
                            }
                            Text(
                                text = "最近设备：${state.snapshot.deviceName}" +
                                    if (state.snapshot.payloadSizeLabel.isNotBlank()) " · ${state.snapshot.payloadSizeLabel}" else "",
                                fontSize = 11.sp,
                                color = palette.inkMuted
                            )
                        } else {
                            Text(
                                text = "云空间尚无快照，点击下方按钮即可开启跨端增量同步。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }

                        (state.statusBanner ?: state.errorMessage)?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }

                        LiquidGlassProminentButton(
                            onClick = {
                                if (state.syncMode == CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS) {
                                    onUploadIncremental(state.inviteCode.trim())
                                } else {
                                    onDownloadMerge()
                                }
                            },
                            enabled = !state.backupBanner.isRunning,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = if (state.syncMode == CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS) {
                                    Icons.Rounded.CloudUpload
                                } else {
                                    Icons.Rounded.CloudDownload
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (state.syncMode == CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS) {
                                    "立即增量上传（本地覆盖云端）"
                                } else {
                                    "立即从云端恢复合并"
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassCapsuleButton(
                                onClick = {
                                    holder.markCopiedWorkspaceLink()
                                    onCopyWorkspaceUrl(state.workspaceUrl)
                                },
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("复制网页工作台", fontSize = 12.sp)
                            }
                            LiquidGlassCapsuleButton(
                                onClick = onDeleteCloudSnapshot,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text("清空云快照", fontSize = 12.sp, color = palette.destructiveInk)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudStatTile(title: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalAppSkinPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.groupedCanvas)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = title, fontSize = 11.sp, color = palette.inkMuted)
        Text(text = value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
    }
}

@Composable
private fun CloudInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val palette = LocalAppSkinPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(CapsuleShape)
            .background(palette.groupedCanvas)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, fontSize = 13.sp, color = palette.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
