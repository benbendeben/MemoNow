package com.example.memonow.schedule

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.memonow.data.AppDatabase
import com.example.memonow.data.toCard
import com.example.memonow.data.toEntity
import com.example.memonow.display.LiveUpdateManager
import com.example.memonow.display.WidgetRefresh
import com.example.memonow.model.CardStatus
import com.example.memonow.model.isToday

/**
 * 跨天滚动：每天 0:05 唤醒，把「到期日变成今天」的待展示卡片自动上屏，
 * 并让它们自然进入「今天」页（由 isToday() 按日期实时计算，无需搬数据）。
 * 完成后续排下一天的任务，由 [CardScheduler.scheduleDailyRollover] 保证。
 */
class DailyRolloverWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.get(applicationContext).cardDao()
        val live = LiveUpdateManager(applicationContext)
        dao.getAll().map { it.toCard() }
            .filter { it.isToday() && it.status == CardStatus.PENDING && !it.pinned }
            .forEach { card ->
                // 与 ShowCardWorker / 手动上屏保持一致：自动上屏也要标记 pinned，
                // 否则按钮仍显示「上屏」而不是「已上屏」，用户无法一键下屏。
                val shown = card.copy(status = CardStatus.SHOWING, snoozeUntil = null, pinned = true)
                dao.update(shown.toEntity())
                live.show(shown)
            }
        // 跨天兜底：即使没有任何卡片需要自动上屏，也让小组件重绘一次
        // （重新读磁盘库、刷新排序；不按日期过滤，所以未完成集合不会因跨天丢失）。
        WidgetRefresh.request(applicationContext)
        // 续排次日
        CardScheduler(applicationContext).scheduleDailyRollover()
        return Result.success()
    }
}
