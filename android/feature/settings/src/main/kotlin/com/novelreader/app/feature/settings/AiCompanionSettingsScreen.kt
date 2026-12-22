package com.novelreader.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import java.util.Locale

/**
 * AI Reading Companion Settings screen (`HideMainDockEffect(active = true)`):
 * - OpenAI-compatible endpoint URL, model name, API key callback -> Android Keystore
 * - Temperature slider, spoiler-free guard switch, Test Connection button + status
 */
@Composable
fun AiCompanionSettingsScreen(
    stateHolder: AiCompanionSettingsStateHolder = remember { AiCompanionSettingsStateHolder() },
    onBack: () -> Unit,
    onSaveConfig: (AiCompanionSettingsUiState) -> Unit = {},
    onTestConnection: (AiCompanionSettingsUiState) -> Unit = {},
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
                            text = "AI 伴读设置",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "OpenAI 兼容 SSE 流式伴读 · 无剧透边界保护",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "endpoint") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("模型接口配置", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                        OutlinedTextField(
                            value = state.endpointUrl,
                            onValueChange = stateHolder::updateEndpointUrl,
                            label = { Text("OpenAI 兼容 Endpoint") },
                            placeholder = { Text("https://api.openai.com/v1/chat/completions") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.modelName,
                            onValueChange = stateHolder::updateModelName,
                            label = { Text("模型名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.apiKey,
                            onValueChange = stateHolder::updateApiKey,
                            label = { Text("API Key（Android Keystore 加密存储）") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "tuning") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("采样温度（Temperature）", fontSize = 14.sp, color = palette.inkPrimary)
                            Text(
                                text = String.format(Locale.US, "%.2f", state.temperature),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent
                            )
                        }
                        Slider(
                            value = state.temperature,
                            onValueChange = stateHolder::setTemperature,
                            valueRange = 0f..1.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            )
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("严格无剧透保护", fontSize = 14.sp, color = palette.inkPrimary)
                                Text(
                                    text = "仅向 AI 提供当前已读章节与字符偏移前的上下文，严禁泄露未读剧情",
                                    fontSize = 11.sp,
                                    color = palette.inkMuted
                                )
                            }
                            Switch(
                                checked = state.spoilerFreeGuardEnabled,
                                onCheckedChange = stateHolder::setSpoilerFreeGuard,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkMuted,
                                    uncheckedTrackColor = palette.cardBorder
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassProminentButton(
                                onClick = {
                                    onSaveConfig(state)
                                    stateHolder.setTesting(false, "已加密保存 AI 伴读配置")
                                },
                                enabled = state.isConfigured,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("保存配置")
                            }
                            LiquidGlassCapsuleButton(
                                onClick = {
                                    stateHolder.setTesting(true, "正在测试模型连接...")
                                    onTestConnection(state)
                                },
                                enabled = state.isConfigured && !state.isTestingConnection,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(if (state.isTestingConnection) "测试中..." else "测试连接")
                            }
                        }

                        state.testStatusMessage?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }
        }
    }
}
