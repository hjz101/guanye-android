package com.novelreader.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.novelreader.app.MainActivity
import com.novelreader.app.core.sync.ReadingWidgetSnapshot
import com.novelreader.app.core.sync.ReadingWidgetSnapshotStore
import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils

class DailyQuoteGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = ReadingWidgetSnapshotStore.forContext(context).load()
        provideContent {
            DailyQuoteWidgetContent(context = context, snapshot = snapshot)
        }
    }
}

class DailyQuoteGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyQuoteGlanceWidget()
}

@Composable
private fun DailyQuoteWidgetContent(
    context: Context,
    snapshot: ReadingWidgetSnapshot
) {
    val fallback = AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = false)
    val cardColor = ThemeColorUtils.parseHexColor(snapshot.paletteCardHex) ?: fallback.cardSurface
    val inkColor = ThemeColorUtils.parseHexColor(snapshot.paletteInkHex) ?: fallback.inkPrimary
    val accentColor = ThemeColorUtils.parseHexColor(snapshot.paletteAccentHex) ?: fallback.accent
    val mutedInk = inkColor.copy(alpha = 0.65f)

    val launchIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(snapshot.quoteDeepLinkUri),
        context,
        MainActivity::class.java
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(ColorProvider(cardColor))
            .clickable(actionStartActivity(launchIntent))
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Text(
                text = "观页 · 每日金句",
                style = TextStyle(
                    color = ColorProvider(accentColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "今日 ${snapshot.todayReadingMinutes}/${snapshot.dailyGoalMinutes}m · 连续 ${snapshot.streakDays} 天",
                style = TextStyle(
                    color = ColorProvider(mutedInk),
                    fontSize = 10.sp
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        Text(
            text = "「${snapshot.dailyQuoteText}」",
            maxLines = 3,
            style = TextStyle(
                color = ColorProvider(inkColor),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = "—— ${snapshot.dailyQuoteSource}",
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(mutedInk),
                fontSize = 11.sp
            )
        )
    }
}
