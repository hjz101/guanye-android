package com.novelreader.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore

/**
 * Privacy Lock Settings screen (`HideMainDockEffect(active = true)`):
 * - Biometric lock toggle (`BiometricPrompt`)
 * - Auto-lock grace seconds selector
 * - `FLAG_SECURE` screenshot & recents shield toggle
 * - Clear notice that locking automatically aborts active Update Radar scans
 */
@Composable
fun PrivacyLockSettingsScreen(
    stateHolder: PrivacyLockStateHolder = remember { PrivacyLockStateHolder() },
    onBack: () -> Unit,
    onConfigChanged: (PrivacyLockUiState) -> Unit = {},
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
                            text = "隐私锁与防截屏保护",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "BiometricPrompt 生物识别 · FLAG_SECURE 遮罩",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "toggles") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("启用生物识别应用锁", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Text("切回前台时通过指纹 / 面容 / 设备凭据解锁", fontSize = 12.sp, color = palette.inkSecondary)
                            }
                            Switch(
                                checked = state.biometricLockEnabled,
                                onCheckedChange = {
                                    stateHolder.setBiometricLockEnabled(it)
                                    onConfigChanged(stateHolder.uiState.value)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkMuted,
                                    uncheckedTrackColor = palette.cardBorder
                                )
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("多任务卡片防窥与防截屏（FLAG_SECURE）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Text("开启后切后台自动隐藏应用缩略图并屏蔽系统截屏", fontSize = 12.sp, color = palette.inkSecondary)
                            }
                            Switch(
                                checked = state.flagSecureScreenshotShield,
                                onCheckedChange = {
                                    stateHolder.setFlagSecureEnabled(it)
                                    onConfigChanged(stateHolder.uiState.value)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkMuted,
                                    uncheckedTrackColor = palette.cardBorder
                                )
                            )
                        }

                        Text("后台宽限自动锁定时间", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PrivacyLockStateHolder.gracePeriodOptions.forEach { (sec, label) ->
                                val selected = state.autoLockGraceSeconds == sec
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(
                                            if (selected) palette.accent.copy(alpha = 0.16f)
                                            else palette.groupedCanvas
                                        )
                                        .clickable {
                                            stateHolder.setAutoLockGraceSeconds(sec)
                                            onConfigChanged(stateHolder.uiState.value)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) palette.accent else palette.inkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "radar_notice") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "安全联动：当隐私锁触发锁定时，系统会自动中止正在运行的追更雷达扫描与迟到结果写回，避免锁屏状态下泄露书架动态。",
                            fontSize = 12.sp,
                            color = palette.inkSecondary,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
    }
}
