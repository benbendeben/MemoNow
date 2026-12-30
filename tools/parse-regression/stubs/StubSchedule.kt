@file:Suppress("unused", "UNUSED_PARAMETER")
package com.example.memonow.schedule

import com.example.memonow.model.Card

/** 调度桩：回归台不验证 WorkManager 定时，只验证入库/去重语义。 */
class CardScheduler {
    suspend fun schedule(card: Card) {}
    suspend fun cancel(id: Long) {}
    suspend fun rescheduleAll(list: List<Card>) {}
    suspend fun scheduleDailyRollover() {}
}
