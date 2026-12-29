package com.novelreader.app.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.novelreader.app.MainActivity
import com.novelreader.app.core.model.BookEntity

/**
 * Android 13–16 native Live Progress Notifications (Update Radar & Offline Downloads)
 * and `ShortcutManagerCompat` dynamic launcher shortcuts for recent books (zero GMS).
 */
class GuanyeLiveNotificationManager(private val context: Context) {

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            "追更与离线缓存进度",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示追更雷达扫描与章节离线缓存进度"
            setShowBadge(false)
        }
        manager.createNotificationChannel(progressChannel)
    }

    fun updateRadarProgress(completed: Int, total: Int, newlyUpdated: Int, isRunning: Boolean) {
        if (!canPostNotifications()) return
        val contentText = if (isRunning) {
            "已检查 $completed / $total 本 · 发现 $newlyUpdated 本更新"
        } else {
            "追更完成 · 发现 $newlyUpdated 本有新章节"
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("观页 · 追更雷达")
            .setContentText(contentText)
            .setOngoing(isRunning)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), completed.coerceIn(0, total.coerceAtLeast(1)), total <= 0)
            .setContentIntent(deepLinkPendingIntent("guanye://resume", REQUEST_RADAR))
            .setAutoCancel(!isRunning)

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_RADAR, builder.build())
        }
    }

    fun updateDownloadProgress(bookTitle: String, completed: Int, total: Int, isRunning: Boolean) {
        if (!canPostNotifications()) return
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("观页 · 离线缓存")
            .setContentText("《$bookTitle》 $completed / $total 章")
            .setOngoing(isRunning)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), completed.coerceIn(0, total.coerceAtLeast(1)), false)
            .setContentIntent(deepLinkPendingIntent("guanye://resume", REQUEST_DOWNLOAD))
            .setAutoCancel(!isRunning)

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_DOWNLOAD, builder.build())
        }
    }

    fun publishRecentBookShortcuts(books: List<BookEntity>) {
        val recent = books
            .filterNot { it.isPrivate }
            .sortedByDescending { it.lastReadAt }
            .take(MAX_DYNAMIC_SHORTCUTS)
        val shortcuts = recent.map { book ->
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("guanye://open?bookId=${book.id}"),
                context,
                MainActivity::class.java
            )
            ShortcutInfoCompat.Builder(context, "recent_${book.id}")
                .setShortLabel(book.title.take(16).ifBlank { "继续阅读" })
                .setLongLabel("继续阅读《${book.title}》")
                .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_agenda))
                .setIntent(intent)
                .build()
        }
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }
    }

    private fun canPostNotifications(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun deepLinkPendingIntent(uri: String, requestCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_PROGRESS = "guanye_live_progress"
        private const val NOTIFICATION_ID_RADAR = 4201
        private const val NOTIFICATION_ID_DOWNLOAD = 4202
        private const val REQUEST_RADAR = 4211
        private const val REQUEST_DOWNLOAD = 4212
        private const val MAX_DYNAMIC_SHORTCUTS = 3
    }
}
