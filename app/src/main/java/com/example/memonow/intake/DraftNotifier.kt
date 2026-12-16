package com.example.memonow.intake

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.memonow.MainActivity
import com.example.memonow.R
import com.example.memonow.model.Card

/** 自动识别成草稿后给一条低打扰提示，点开进 App 到「我的 → 收件箱」确认 */
object DraftNotifier {
    private const val CHANNEL = "memonow_draft"
    private const val CHANNEL_ADDED = "memonow_sms_added"

    fun notify(context: Context, item: CapturedItem) {
        val compat = NotificationManagerCompat.from(context)
        if (!compat.areNotificationsEnabled()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL, "待确认草稿", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "通知/截屏自动识别出的卡片草稿，需你确认才会入库" }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        // getLaunchIntentForPackage 在个别系统/多用户场景会返回 null；
        // 兜底到显式 MainActivity，避免 PendingIntent 拿到空 Intent 而抛 NPE。
        val launch = (context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, item.id.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val label = Card.LABELS[Card.kindOf(item.kind)].orEmpty()
        val first = item.fields.values.firstOrNull().orEmpty().take(24)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_ticket)
            .setContentTitle("识别到 1 张待确认卡片")
            .setContentText("${item.source} · $label $first")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${item.source} · $label\n$first\n点开确认后才会加入卡片"))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        // API 33+ 未授予 POST_NOTIFICATIONS 时 notify 会抛异常，静默降级为「只在收件箱里看」
        runCatching { compat.notify(item.id.hashCode(), notification) }
    }

    /** 短信实时识别成功：卡片已直接入库，给一条低打扰提示，点开就能看到。 */
    fun notifySmsAdded(context: Context, card: Card) {
        val compat = NotificationManagerCompat.from(context)
        if (!compat.areNotificationsEnabled()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ADDED, "短信自动入库", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "新快递短信已在本机识别并自动加入卡片" }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val launch = (context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, card.title.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val code = card.fields["取件码"].orEmpty()
        val notification = NotificationCompat.Builder(context, CHANNEL_ADDED)
            .setSmallIcon(R.drawable.ic_notif_ticket)
            .setContentTitle("已自动加入 1 张取件卡片")
            .setContentText("${card.title} · 取件码 $code")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${card.title}\n取件码 $code\n${card.fields["地址"].orEmpty()}\n已直接入库，无需确认")
            )
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { compat.notify(card.title.hashCode(), notification) }
    }
}
