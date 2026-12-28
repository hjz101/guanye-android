package com.novelreader.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.EyeCareSettingsConfig
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.SceneAutomationConfig
import com.novelreader.app.core.theme.SceneScheduleMode
import com.novelreader.app.core.theme.SolarTimeCalculator
import com.novelreader.app.core.theme.SolarWindow
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import kotlin.math.roundToInt

/**
 * Eye Care reading filter settings screen (`EyeCareSettingsConfig` in `:core:theme`):
 * warmth slider, blue-light amber filter toggle, dim floor slider, focus-break reminder interval,
 * and live warm-tint reading preview card.
 */
@Composable
fun EyeCareSettingsScreen(
    config: EyeCareSettingsConfig,
    onConfigChange: (EyeCareSettingsConfig) -> Unit,
    onBack: () -> Unit,
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    BackHandler(onBack = onBack)
    val palette = LocalAppSkinPalette.current
    val warmTintColor = AppSkinPalette.QuotePaperColors.Parchment.accent
    val reminderChoices = remember { listOf(0, 15, 30, 45, 60, 90) }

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
                    LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回阅读与排版") {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("护眼色温滤镜", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                        Text("柔光暖色温 · 夜间降亮遮罩 · 专注用眼提醒", fontSize = 12.sp, color = palette.inkMuted)
                    }
                }
            }

            // Live eye-care reading preview card
            item(key = "preview") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.cardSurface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.RemoveRedEye, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            Text("正文护眼实时预览", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                        }
                        Text(
                            text = "山中无历日，寒尽不知年。暖光护眼滤镜在阅读正文上层柔和覆盖，降低高能蓝光刺激同时保持字迹清晰锐利。",
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = palette.inkPrimary
                        )
                    }
                    if (config.effectiveWarmthOverlayAlpha > 0.005f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(warmTintColor.copy(alpha = config.effectiveWarmthOverlayAlpha))
                        )
                    }
                    if (config.effectiveDimOverlayAlpha > 0.005f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(palette.shelfShadow.copy(alpha = config.effectiveDimOverlayAlpha))
                        )
                    }
                }
            }

            item(key = "controls") {
                PorcelainBentoCard(glaze = SettingsBentoGlaze.PARCHMENT_AMBER, palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("启用护眼滤镜", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Text("在阅读正文上方平滑叠加柔和暖光与降亮保护", fontSize = 12.sp, color = palette.inkSecondary)
                            }
                            Switch(
                                checked = config.isEnabled,
                                onCheckedChange = { onConfigChange(config.copy(isEnabled = it).normalized()) },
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("蓝光暖琥珀滤镜", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
                                Text("柔和过滤冷白光，更适合夜间长文阅读", fontSize = 11.sp, color = palette.inkSecondary)
                            }
                            Switch(
                                checked = config.blueLightFilterEnabled,
                                onCheckedChange = { onConfigChange(config.copy(blueLightFilterEnabled = it).normalized()) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkMuted,
                                    uncheckedTrackColor = palette.cardBorder
                                )
                            )
                        }

                        Text("暖色温强度：${(config.warmthIntensity * 100).roundToInt()}%", fontSize = 13.sp, color = palette.inkPrimary)
                        Slider(
                            value = config.warmthIntensity,
                            onValueChange = { onConfigChange(config.copy(warmthIntensity = it).normalized()) },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            )
                        )

                        Text("夜间额外压暗遮罩：${(config.dimOverlayAlpha * 100).roundToInt()}%", fontSize = 13.sp, color = palette.inkPrimary)
                        Slider(
                            value = config.dimOverlayAlpha,
                            onValueChange = { onConfigChange(config.copy(dimOverlayAlpha = it).normalized()) },
                            valueRange = 0f..0.55f,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            )
                        )

                        Text("专注用眼休息提醒", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            reminderChoices.forEach { mins ->
                                val selected = config.focusBreakReminderMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(CapsuleShape)
                                        .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                        .clickable {
                                            onConfigChange(config.copy(focusBreakReminderMinutes = mins).normalized())
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (mins == 0) "关闭" else "${mins} 分钟",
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

/**
 * Day/Night Scene Automation Settings screen (`SceneAutomationConfig` & `SolarTimeCalculator` in `:core:theme`).
 */
@Composable
fun SceneAutomationSettingsScreen(
    config: SceneAutomationConfig,
    availablePacks: List<ThemePack>,
    onConfigChange: (SceneAutomationConfig) -> Unit,
    onBack: () -> Unit,
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    BackHandler(onBack = onBack)
    val palette = LocalAppSkinPalette.current
    val todaySolar = remember { SolarTimeCalculator.solarWindow() }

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
                    LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回阅读与排版") {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("昼夜场景自动换肤", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                        Text("离线太阳历日出日落 · 定时段自动切换日夜主题包", fontSize = 12.sp, color = palette.inkMuted)
                    }
                }
            }

            item(key = "mode_card") {
                PorcelainBentoCard(glaze = SettingsBentoGlaze.PARCHMENT_AMBER, palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("开启昼夜自动换肤", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Text("自动在日间清朗主题与夜间深色主题之间平滑切换", fontSize = 12.sp, color = palette.inkSecondary)
                            }
                            Switch(
                                checked = config.isEnabled,
                                onCheckedChange = { onConfigChange(config.copy(isEnabled = it).normalized()) },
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SceneScheduleMode.entries.forEach { mode ->
                                val selected = config.mode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(CapsuleShape)
                                        .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                        .clickable { onConfigChange(config.copy(mode = mode).normalized()) }
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) palette.accent else palette.inkPrimary
                                    )
                                }
                            }
                        }

                        if (config.mode == SceneScheduleMode.SOLAR) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "今日离线估算日出日落：${todaySolar.formattedRange}",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                            }
                        } else {
                            ScheduleMinuteStepper(
                                label = "日间主题生效时间",
                                minutes = config.dayStartMinute,
                                palette = palette,
                                onChange = { onConfigChange(config.copy(dayStartMinute = it).normalized()) }
                            )
                            ScheduleMinuteStepper(
                                label = "夜间主题生效时间",
                                minutes = config.nightStartMinute,
                                palette = palette,
                                onChange = { onConfigChange(config.copy(nightStartMinute = it).normalized()) }
                            )
                        }
                    }
                }
            }

            item(key = "day_pack_picker") {
                ScenePackPickerCard(
                    title = "日间绑定主题包",
                    selectedPackId = config.dayPackId,
                    packs = availablePacks,
                    palette = palette,
                    onSelectPack = { id -> onConfigChange(config.copy(dayPackId = id).normalized()) }
                )
            }

            item(key = "night_pack_picker") {
                ScenePackPickerCard(
                    title = "夜间绑定主题包",
                    selectedPackId = config.nightPackId,
                    packs = availablePacks,
                    palette = palette,
                    onSelectPack = { id -> onConfigChange(config.copy(nightPackId = id).normalized()) }
                )
            }
        }
    }
}

@Composable
private fun ScheduleMinuteStepper(
    label: String,
    minutes: Int,
    palette: AppSkinPalette,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = "$label：${SolarWindow.formatMinutes(minutes)}", fontSize = 13.sp, color = palette.inkPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LiquidGlassCapsuleButton(
                onClick = { onChange((minutes - 30 + 1440) % 1440) },
                palette = palette
            ) {
                Text("-30m", fontSize = 11.sp)
            }
            LiquidGlassCapsuleButton(
                onClick = { onChange((minutes + 30) % 1440) },
                palette = palette
            ) {
                Text("+30m", fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ScenePackPickerCard(
    title: String,
    selectedPackId: String,
    packs: List<ThemePack>,
    palette: AppSkinPalette,
    onSelectPack: (String) -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
            packs.forEach { pack ->
                val selected = pack.id == selectedPackId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.groupedCanvas)
                        .clickable { onSelectPack(pack.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pack.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) palette.accent else palette.inkPrimary
                        )
                        Text(text = pack.tagline, fontSize = 11.sp, color = palette.inkSecondary)
                    }
                    if (selected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
