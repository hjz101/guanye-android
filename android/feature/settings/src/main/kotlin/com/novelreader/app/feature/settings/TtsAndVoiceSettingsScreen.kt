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
import java.util.Locale

/**
 * TTS & Voice Settings screen (`HideMainDockEffect(active = true)`):
 * - Engine selector: 系统 TTS / EdgeTTS / 自定义 HTTP
 * - Voice preset picker, speech rate & pitch sliders
 * - Multi-voice dialogue toggle, smart-speed silence skip, default sleep timer
 */
@Composable
fun TtsAndVoiceSettingsScreen(
    stateHolder: TtsSettingsStateHolder = remember { TtsSettingsStateHolder() },
    onBack: () -> Unit,
    onConfigChanged: (TtsSettingsUiState) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val state by stateHolder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    val sleepOptions = remember {
        listOf(0 to "关闭", 15 to "15 分", 30 to "30 分", 60 to "60 分", -1 to "本章节末")
    }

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
                            text = "听书与朗读语音",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "Media3 锁屏与蓝牙控制 · 零 GMS 语音管线",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Engine selector
            item(key = "engine") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "朗读引擎",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TtsEngineOption.entries.forEach { option ->
                                val selected = state.engine == option
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(
                                            if (selected) palette.accent.copy(alpha = 0.16f)
                                            else palette.groupedCanvas
                                        )
                                        .clickable {
                                            stateHolder.selectEngine(option)
                                            onConfigChanged(stateHolder.uiState.value)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = option.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) palette.accent else palette.inkPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (state.engine == TtsEngineOption.CUSTOM_HTTP) {
                            OutlinedTextField(
                                value = state.customHttpEndpoint,
                                onValueChange = {
                                    stateHolder.updateCustomHttpEndpoint(it)
                                    onConfigChanged(stateHolder.uiState.value)
                                },
                                label = { Text("自定义 HTTP TTS 模板地址") },
                                placeholder = { Text("https://tts.example.com/speak?text={{text}}") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Voice preset picker
            item(key = "voices") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "音色预设",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        state.availableVoicesForEngine.forEach { preset ->
                            val selected = state.selectedVoiceId == preset.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 46.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) palette.accent.copy(alpha = 0.12f)
                                        else palette.groupedCanvas
                                    )
                                    .clickable {
                                        stateHolder.selectVoice(preset.id)
                                        onConfigChanged(stateHolder.uiState.value)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = preset.displayName,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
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
                    }
                }
            }

            // Speech rate & pitch sliders
            item(key = "sliders") {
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
                            Text("语速", fontSize = 14.sp, color = palette.inkPrimary)
                            Text(
                                text = String.format(Locale.US, "%.2fx", state.speechRate),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent
                            )
                        }
                        Slider(
                            value = state.speechRate,
                            onValueChange = {
                                stateHolder.setSpeechRate(it)
                                onConfigChanged(stateHolder.uiState.value)
                            },
                            valueRange = 0.5f..2.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("音调", fontSize = 14.sp, color = palette.inkPrimary)
                            Text(
                                text = String.format(Locale.US, "%.2f", state.pitch),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent
                            )
                        }
                        Slider(
                            value = state.pitch,
                            onValueChange = {
                                stateHolder.setPitch(it)
                                onConfigChanged(stateHolder.uiState.value)
                            },
                            valueRange = 0.5f..2.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            )
                        )
                    }
                }
            }

            // Dialogue & smart-speed toggles + sleep timer default
            item(key = "enhancements") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("多角色对话拆分朗读", fontSize = 14.sp, color = palette.inkPrimary)
                                Text("自动区分旁白与引号内人物对白音色", fontSize = 11.sp, color = palette.inkMuted)
                            }
                            Switch(
                                checked = state.multiVoiceDialogueEnabled,
                                onCheckedChange = {
                                    stateHolder.setMultiVoiceDialogue(it)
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
                                Text("智能跳过静音", fontSize = 14.sp, color = palette.inkPrimary)
                                Text("自动缩短句间停顿，听书节奏更紧凑", fontSize = 11.sp, color = palette.inkMuted)
                            }
                            Switch(
                                checked = state.smartSpeedSilenceSkip,
                                onCheckedChange = {
                                    stateHolder.setSmartSpeedSilenceSkip(it)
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

                        Text("默认睡眠定时", fontSize = 14.sp, color = palette.inkPrimary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            sleepOptions.forEach { (minutes, label) ->
                                val selected = state.defaultSleepTimerMinutes == minutes
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(
                                            if (selected) palette.accent.copy(alpha = 0.16f)
                                            else palette.groupedCanvas
                                        )
                                        .clickable {
                                            stateHolder.setDefaultSleepTimerMinutes(minutes)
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
        }
    }
}
