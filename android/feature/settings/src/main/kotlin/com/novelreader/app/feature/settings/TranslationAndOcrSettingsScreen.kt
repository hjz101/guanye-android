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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore

/**
 * GMS-Free Translation & Manga OCR Settings screen (`HideMainDockEffect(active = true)`):
 * - Clear Zero-GMS architecture indicator (no ML Kit / Play Services)
 * - OpenAI-compatible / Custom HTTP translation endpoint + API key + model + target language
 * - OCR provider mode selector: 本地 ONNX 模型 / 视觉 AI API / 关闭
 */
@Composable
fun TranslationAndOcrSettingsScreen(
    stateHolder: TranslationAndOcrStateHolder = remember { TranslationAndOcrStateHolder() },
    onBack: () -> Unit,
    onSaveConfig: (TranslationAndOcrUiState) -> Unit = {},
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
                            text = "翻译与漫画 OCR",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "双语对照翻译 · 漫画气泡识别",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Explicit Zero-GMS indicator card
            item(key = "zero_gms_badge") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "100% 免 GMS 离线与直连架构",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "不依赖 Google ML Kit 或 Play Services，华为/鸿蒙及国内机型开箱即用。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            }

            // Translation endpoint config
            item(key = "translation") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "双语翻译接口（OpenAI 兼容 / 自定义 HTTP）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        OutlinedTextField(
                            value = state.apiEndpoint,
                            onValueChange = stateHolder::updateApiEndpoint,
                            label = { Text("接口地址") },
                            placeholder = { Text("https://api.openai.com/v1/chat/completions") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.apiKey,
                            onValueChange = stateHolder::updateApiKey,
                            label = { Text("API Key（Keystore 加密保存）") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = state.modelName,
                            onValueChange = stateHolder::updateModelName,
                            label = { Text("模型名称") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("目标翻译语言", fontSize = 13.sp, color = palette.inkSecondary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TranslationAndOcrStateHolder.supportedTargetLanguages.forEach { lang ->
                                val selected = state.targetLanguage == lang
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(
                                            if (selected) palette.accent.copy(alpha = 0.16f)
                                            else palette.groupedCanvas
                                        )
                                        .clickable { stateHolder.selectTargetLanguage(lang) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lang,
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

            // OCR Provider mode selector
            item(key = "ocr") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "漫画 OCR 识别模式",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )

                        OcrProviderMode.entries.forEach { mode ->
                            val selected = state.ocrMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) palette.accent.copy(alpha = 0.12f)
                                        else palette.groupedCanvas
                                    )
                                    .clickable { stateHolder.selectOcrMode(mode) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = mode.displayName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) palette.accent else palette.inkPrimary
                                    )
                                    Text(
                                        text = mode.subtitle,
                                        fontSize = 11.sp,
                                        color = palette.inkSecondary
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "已选中",
                                        tint = palette.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (state.ocrMode == OcrProviderMode.LOCAL_ONNX) {
                            OutlinedTextField(
                                value = state.localOnnxModelPath,
                                onValueChange = stateHolder::updateLocalOnnxModelPath,
                                label = { Text("本地 ONNX 模型目录（按需加载，不打入 APK）") },
                                placeholder = { Text("/sdcard/Guanye/ocr-onnx/") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        LiquidGlassProminentButton(
                            onClick = {
                                onSaveConfig(state)
                                stateHolder.setStatusMessage("已保存免 GMS 翻译与 OCR 配置")
                            },
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("保存配置")
                        }

                        state.statusMessage?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }
                    }
                }
            }
        }
    }
}
