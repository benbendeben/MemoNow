package com.example.memonow.schedule

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.memonow.model.Card
import com.example.memonow.model.CardStatus
import com.example.memonow.model.ShowMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 卡片上屏调度（P6）。把「到点自动上屏（ShowMode.AUTO）」的卡片交给 WorkManager，
 * 在 startAt 时刻触发 [ShowCardWorker]。WorkManager 跨重启保留任务，无需额外处理。
 */
@Singleton
class CardScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val wm = WorkManager.getInstance(context)

    /** 为单张卡片排程（仅 AUTO 且未来时间；已完成不排，已延后按 snoozeUntil 排） */
    fun schedule(card: Card) {
        if (card.showMode != ShowMode.AUTO) return
        if (card.status == CardStatus.DONE) { cancel(card.id); return }
        val start = if (card.status == CardStatus.SNOOZED) card.snoozeUntil else card.startAt
        if (start == null) return
        val delay = start - System.currentTimeMillis()
        if (delay <= 1000) return // 已过期或即时，交给手动上屏，避免打扰
        val req = OneTimeWorkRequestBuilder<ShowCardWorker>()
            .setInputData(Data.Builder().putLong("card_id", card.id).build())
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork(unique(card.id), ExistingWorkPolicy.REPLACE, req)
    }

    fun cancel(cardId: Long) {
        wm.cancelUniqueWork(unique(cardId))
    }

    /**
     * 跨天滚动：每天 0:05 唤醒 [DailyRolloverWorker]，
     * 让「到期日变成今天」的卡片自动上屏并进入「今天」。
     * 用一次性任务 + Worker 末尾续排，比周期任务更贴合自然日边界。
     */
    fun scheduleDailyRollover() {
        val next = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val delay = next - System.currentTimeMillis()
        if (delay <= 0) return
        val req = OneTimeWorkRequestBuilder<DailyRolloverWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniqueWork("daily-rollover", ExistingWorkPolicy.REPLACE, req)
    }

    /** 全量重排（启动时调用，恢复因重启丢失的调度） */
    fun rescheduleAll(cards: List<Card>) {
        cards.forEach { cancel(it.id); schedule(it) }
    }

    private fun unique(id: Long) = "show-card-$id"
}
