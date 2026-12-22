package com.novelreader.app.tile

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.novelreader.app.MainActivity

/**
 * Quick Settings tile launching `guanye://resume` to jump straight back into the last-read book.
 */
class ContinueReadingTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            subtitle = "观页续读"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        launchDeepLink("guanye://resume")
    }

    private fun launchDeepLink(uriString: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString), this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                REQUEST_CODE_RESUME,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val REQUEST_CODE_RESUME = 4101
    }
}
