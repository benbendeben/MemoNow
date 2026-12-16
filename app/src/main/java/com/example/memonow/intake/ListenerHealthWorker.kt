package com.example.memonow.intake

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.memonow.data.PrivacyPrefs

/**
 * 通知监听服务健康自检（15 分钟一次，对齐 parcel 的 NotificationListenerHealthWorker）。
 *
 * 背景：通知监听服务即使开了前台保活，仍可能在国产 ROM 的深度清理 / 系统回收下与系统断绑，
 * 而「通知使用权」开关显示仍开——即「假死」。周期自检发现「开关开着但 connected=false」
 * 时，用组件翻转 + rebind 强制重绑，把服务救回来，用户全程无感。
 *
 * 隐私：本 Worker 只检查开关与连接状态、做组件重绑，不读取任何通知文字。
 * 只有在用户已同意隐私政策、且已开通知使用权时才动作，尊重用户选择。
 */
class ListenerHealthWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        // 未同意隐私政策 / 未开通知使用权 → 不做任何保活动作
        if (!PrivacyPrefs.hasAgreed(ctx)) return Result.success()
        if (!NotificationListener.isEnabled(ctx)) return Result.success()

        if (!NotificationListener.connected) {
            // 开关开着却没连上 = 疑似假死：组件翻转强制系统重绑，再补一次 rebind。
            NotificationListener.toggleComponent(ctx)
            NotificationListener.rebind(ctx)
        } else {
            // 已连接也轻推一次 rebind（parcel 同款），维持绑定活性，开销极小。
            NotificationListener.rebind(ctx)
        }
        return Result.success()
    }
}
