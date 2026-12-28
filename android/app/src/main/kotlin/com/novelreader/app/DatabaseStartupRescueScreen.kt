package com.novelreader.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton

/**
 * Liquid Glass startup rescue screen mirroring iOS `SwiftDataStoreRecovery.swift` (`bccaf6d`).
 * Presented instead of crashing if Room database initialization or migration fails, allowing
 * the user to export the raw database file safely or reset and rebuild a fresh database.
 */
@Composable
fun DatabaseStartupRescueScreen(
    errorSummary: String,
    statusMessage: String?,
    onExportCorruptDatabase: () -> Unit,
    onResetAndRebuildDatabase: () -> Unit,
    onRetryOpenDatabase: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppSkinPalette.current
    GroupedStudyCanvas(
        modifier = modifier.fillMaxSize(),
        palette = palette
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "观页数据库启动救援",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "本地书架数据库初始化遇到异常，已暂停加载以保护您的数据。",
                fontSize = 14.sp,
                color = palette.inkSecondary
            )
            Spacer(modifier = Modifier.height(18.dp))

            GroupedStudyCard(
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "诊断摘要",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent
                    )
                    Text(
                        text = errorSummary.ifBlank { "未知数据库初始化错误" },
                        fontSize = 13.sp,
                        color = palette.inkPrimary
                    )
                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            LiquidGlassProminentButton(
                onClick = onExportCorruptDatabase,
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "导出故障数据库备份")
            }

            Spacer(modifier = Modifier.height(12.dp))

            LiquidGlassCapsuleButton(
                onClick = onRetryOpenDatabase,
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "重试打开数据库",
                    color = palette.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LiquidGlassCapsuleButton(
                onClick = onResetAndRebuildDatabase,
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "备份并重置数据库以继续启动",
                    color = palette.destructiveInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
