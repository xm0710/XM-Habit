package com.xm.habit.widget

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.xm.habit.data.RepoHolder
import com.xm.habit.data.Repository
import com.xm.habit.ui.MainActivity
import java.time.LocalDate

class SevenGridTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = getString(com.xm.habit.R.string.tile_label)
            state = Tile.STATE_ACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // 磁贴点击：对今日未完成的活跃习惯各打卡一次，再打开 App
        val repo = RepoHolder.get(this)
        val today = LocalDate.now().toString()
        val checks = repo.checks().filter { it.date == today }.associateBy { it.habitId }
        repo.habits(false).forEach { h ->
            if ((checks[h.id]?.count ?: 0) == 0 && !repo.isSkipped(h.id, today)) {
                repo.cycleCheck(h.id, today)
            }
        }
        WidgetUpdater.update(this)
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        } else {
            @Suppress("DEPRECATION")
            startActivity(intent)
        }
    }
}
