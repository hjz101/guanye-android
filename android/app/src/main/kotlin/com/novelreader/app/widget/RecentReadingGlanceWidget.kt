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
import kotlin.math.roundToInt

class RecentReadingGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = ReadingWidgetSnapshotStore.forContext(context).load()
        provideContent {
            RecentReadingWidgetContent(context = context, snapshot = snapshot)
        }
    }
}

class RecentReadingGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RecentReadingGlanceWidget()
}

@Composable
private fun RecentReadingWidgetContent(
    context: Context,
    snapshot: ReadingWidgetSnapshot
) {
    val fallback = AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = false)
    val canvasColor = ThemeColorUtils.parseHexColor(snapshot.paletteCanvasHex) ?: fallback.canvasTop
    val inkColor = ThemeColorUtils.parseHexColor(snapshot.paletteInkHex) ?: fallback.inkPrimary
    val accentColor = ThemeColorUtils.parseHexColor(snapshot.paletteAccentHex) ?: fallback.accent
    val mutedInk = inkColor.copy(alpha = 0.68f)

    val launchIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse(snapshot.resumeDeepLinkUri),
        context,
        MainActivity::class.java
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    val percent = (snapshot.clampedBookProgress * 100.0).roundToInt()
    val hasBook = !snapshot.recentBookId.isNullOrBlank() && snapshot.recentBookTitle.isNotBlank()

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(ColorProvider(canvasColor))
            .clickable(actionStartActivity(launchIntent))
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Text(
                text = "观页 · 最近在读",
                style = TextStyle(
                    color = ColorProvider(accentColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = if (hasBook) "$percent%" else "点击开读",
                style = TextStyle(
                    color = ColorProvider(accentColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = if (hasBook) snapshot.recentBookTitle else "还没有在读书籍",
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(inkColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = if (hasBook) {
                snapshot.recentBookChapterTitle.ifBlank { snapshot.recentBookAuthor }
            } else {
                "导入本地 TXT / EPUB 或添加 Legado 书源"
            },
            maxLines = 2,
            style = TextStyle(
                color = ColorProvider(mutedInk),
                fontSize = 12.sp
            )
        )
    }
}
