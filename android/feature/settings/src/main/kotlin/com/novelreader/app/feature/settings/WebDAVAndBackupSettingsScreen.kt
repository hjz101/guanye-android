package com.novelreader.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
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

/**
 * WebDAV Schema v4 & Encrypted `.guanyebackup` Time Machine settings screen
 * (`HideMainDockEffect(active = true)`):
 * - HTTPS WebDAV server URL / username / password (Keystore-backed via host callbacks)
 * - Granular backup scope toggles
 * - Manual Backup / Restore-Merge / Conflict Center modal (`KEEP_LOCAL` / `KEEP_REMOTE` / `MERGE_NEWEST`)
 * - `.guanyebackup` AES-256-GCM encrypted snapshot export & import with password dialog
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDAVAndBackupSettingsScreen(
    stateHolder: WebDAVSettingsStateHolder = remember { WebDAVSettingsStateHolder() },
    onBack: () -> Unit,
    onSaveCredentials: (url: String, username: String, password: String) -> Unit = { _, _, _ -> },
    onManualBackup: (WebDAVSettingsUiState) -> Unit = {},
    onManualRestoreMerge: (WebDAVSettingsUiState) -> Unit = {},
    onApplyConflictResolution: (conflictId: String, choice: SyncConflictResolutionChoice) -> Unit = { _, _ -> },
    onExportEncryptedSnapshot: (password: String) -> Unit = {},
    onImportEncryptedSnapshot: (password: String) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val state by stateHolder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回设置"
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "WebDAV 与时光机备份",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "Schema v4 云同步 · .guanyebackup 跨端加密互通",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // WebDAV server configuration
            item(key = "webdav_config") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "WebDAV 服务器（仅 HTTPS）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        OutlinedTextField(
                            value = state.serverUrl,
                            onValueChange = stateHolder::updateServerUrl,
                            label = { Text("服务器地址") },
                            placeholder = { Text("https://dav.example.com/guanye/") },
                            singleLine = true,
                            isError = state.validationError != null,
                            modifier = Modifier.fillMaxWidth()
                        )
                        state.validationError?.let { err ->
                            Text(text = err, fontSize = 11.sp, color = palette.destructiveInk)
                        }
                        OutlinedTextField(
                            value = state.username,
                            onValueChange = stateHolder::updateUsername,
                            label = { Text("用户名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.password,
                            onValueChange = stateHolder::updatePassword,
                            label = { Text("应用密码 / Token（Android Keystore 加密存储）") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LiquidGlassCapsuleButton(
                            onClick = {
                                onSaveCredentials(
                                    state.serverUrl.trim(),
                                    state.username.trim(),
                                    state.password
                                )
                            },
                            enabled = state.isValidHttpsUrl,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("加密保存凭据")
                        }
                    }
                }
            }

            // Backup scope toggles
            item(key = "scope") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "同步范围",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        BackupScopeSwitchRow(
                            title = "书架与阅读进度",
                            checked = state.scope.includeBooks,
                            palette = palette,
                            onCheckedChange = { v -> stateHolder.updateScope { it.copy(includeBooks = v) } }
                        )
                        BackupScopeSwitchRow(
                            title = "Legado 3.0 书源",
                            checked = state.scope.includeSources,
                            palette = palette,
                            onCheckedChange = { v -> stateHolder.updateScope { it.copy(includeSources = v) } }
                        )
                        BackupScopeSwitchRow(
                            title = "替换与高亮规则",
                            checked = state.scope.includeRules,
                            palette = palette,
                            onCheckedChange = { v -> stateHolder.updateScope { it.copy(includeRules = v) } }
                        )
                        BackupScopeSwitchRow(
                            title = "自定义主题配置",
                            checked = state.scope.includeThemes,
                            palette = palette,
                            onCheckedChange = { v -> stateHolder.updateScope { it.copy(includeThemes = v) } }
                        )
                        BackupScopeSwitchRow(
                            title = "同步主题壁纸与图标资产（仅手动同步）",
                            checked = state.scope.includeThemeAssets,
                            palette = palette,
                            onCheckedChange = { v -> stateHolder.updateScope { it.copy(includeThemeAssets = v) } }
                        )
                    }
                }
            }

            // Manual sync actions + Conflict Center
            item(key = "actions") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassProminentButton(
                                onClick = { onManualBackup(state) },
                                enabled = !state.isSyncing && state.isValidHttpsUrl,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(if (state.isSyncing) "同步中..." else "立即备份")
                            }
                            LiquidGlassCapsuleButton(
                                onClick = { onManualRestoreMerge(state) },
                                enabled = !state.isSyncing && state.isValidHttpsUrl,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("合并恢复")
                            }
                        }

                        LiquidGlassCapsuleButton(
                            onClick = stateHolder::openConflictCenter,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                if (state.unresolvedConflictCount > 0) {
                                    "同步冲突中心（${state.unresolvedConflictCount} 项待处理）"
                                } else {
                                    "同步冲突中心"
                                }
                            )
                        }

                        state.lastSyncSummary?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }

            // Encrypted .guanyebackup Time Machine snapshots
            item(key = "time_machine") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "本地加密时光机（.guanyebackup）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "采用 GYBKENC1 + 10,001 轮 SHA-256 + AES-256-GCM，与 iOS CryptoKit 100% 字节级互通。",
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassProminentButton(
                                onClick = { stateHolder.requestPasswordAction(BackupPasswordAction.EXPORT_SNAPSHOT) },
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("加密导出")
                            }
                            LiquidGlassCapsuleButton(
                                onClick = { stateHolder.requestPasswordAction(BackupPasswordAction.IMPORT_SNAPSHOT) },
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("解密导入")
                            }
                        }
                    }
                }
            }
        }

        // Conflict Center Modal Sheet
        if (state.showConflictCenter) {
            ModalBottomSheet(
                onDismissRequest = stateHolder::dismissConflictCenter,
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
                        Text(
                            text = "同步冲突中心",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        LiquidGlassIconOrb(
                            onClick = stateHolder::dismissConflictCenter,
                            palette = palette,
                            contentDescription = "关闭冲突中心"
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (state.conflicts.isEmpty()) {
                        Text(
                            text = "当前没有未解决的同步冲突。",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(bottom = 24.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                                .padding(bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.conflicts, key = { it.id }) { conflict ->
                                ConflictResolutionCard(
                                    conflict = conflict,
                                    palette = palette,
                                    onResolve = { choice ->
                                        stateHolder.resolveConflict(conflict.id, choice)
                                        onApplyConflictResolution(conflict.id, choice)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Password Dialog for `.guanyebackup` export/import
        state.pendingPasswordAction?.let { action ->
            BackupPasswordDialog(
                action = action,
                palette = palette,
                onConfirm = { password ->
                    stateHolder.requestPasswordAction(null)
                    when (action) {
                        BackupPasswordAction.EXPORT_SNAPSHOT -> onExportEncryptedSnapshot(password)
                        BackupPasswordAction.IMPORT_SNAPSHOT -> onImportEncryptedSnapshot(password)
                    }
                },
                onDismiss = { stateHolder.requestPasswordAction(null) }
            )
        }
    }
}

@Composable
private fun BackupScopeSwitchRow(
    title: String,
    checked: Boolean,
    palette: AppSkinPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, fontSize = 14.sp, color = palette.inkPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.primaryButtonFg,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkMuted,
                uncheckedTrackColor = palette.cardBorder
            )
        )
    }
}

@Composable
private fun ConflictResolutionCard(
    conflict: SyncConflictUiItem,
    palette: AppSkinPalette,
    onResolve: (SyncConflictResolutionChoice) -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "[${conflict.category}] ${conflict.title}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            Text(text = "本地：${conflict.localSummary}", fontSize = 12.sp, color = palette.inkSecondary)
            Text(text = "云端：${conflict.remoteSummary}", fontSize = 12.sp, color = palette.inkSecondary)
            HorizontalDivider(color = palette.cardBorder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SyncConflictResolutionChoice.entries.forEach { choice ->
                    val selected = conflict.resolution == choice
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CapsuleShape)
                            .background(
                                if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas
                            )
                            .clickable { onResolve(choice) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = choice.displayName,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) palette.accent else palette.inkPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupPasswordDialog(
    action: BackupPasswordAction,
    palette: AppSkinPalette,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        titleContentColor = palette.inkPrimary,
        textContentColor = palette.inkSecondary,
        title = {
            Text(
                if (action == BackupPasswordAction.EXPORT_SNAPSHOT) {
                    "设置时光机加密口令"
                } else {
                    "输入时光机解密口令"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "请牢记口令；遗忘后将无法解密对应的 .guanyebackup 快照。",
                    fontSize = 12.sp,
                    color = palette.inkSecondary
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("备份密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            LiquidGlassProminentButton(
                onClick = { onConfirm(password.trim()) },
                enabled = password.trim().isNotEmpty(),
                palette = palette
            ) {
                Text(if (action == BackupPasswordAction.EXPORT_SNAPSHOT) "开始导出" else "开始解密")
            }
        },
        dismissButton = {
            LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "取消") {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    )
}
