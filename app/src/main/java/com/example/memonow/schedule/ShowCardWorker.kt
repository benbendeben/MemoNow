package com.example.memonow.schedule

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.memonow.data.AppDatabase
import com.example.memonow.data.toCard
import com.example.memonow.data.toEntity
import com.example.memonow.display.LiveUpdateManager
import com.example.memonow.model.CardStatus

/**
 * 到点自动上屏的执行体（P6）。WorkManager 在卡片 startAt 时刻唤醒本 Worker，
 * 从 Room 取回卡片并调用 LiveUpdateManager 上屏（锁屏实时活动 / 通知）。
 */
class ShowCardWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong("card_id", -1L)
        if (id <= 0) return Result.failure()
        val dao = AppDatabase.get(applicationContext).cardDao()
        val entity = dao.getById(id) ?: return Result.failure()
        val card = entity.toCard()
        // 已完成 / 已删除的卡片不再上屏
        if (card.status == CardStatus.DONE) return Result.success()
        // 延后到期或到点自动上屏：状态切为「正在请求展示」，并记录已上屏（可手动下屏）
        val shown = card.copy(status = CardStatus.SHOWING, snoozeUntil = null, pinned = true)
        dao.update(shown.toEntity())
        LiveUpdateManager(applicationContext).show(shown)
        return Result.success()
    }
}
