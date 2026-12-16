package com.example.memonow.display

import android.app.Notification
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
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 展示层核心：把卡片以「常驻通知」形式上屏，让内容出现在通知栏与锁屏。
 *
 * 平台事实：安卓自 5.0 起取消了系统自带的「锁屏小组件」，桌面小组件是另一套机制，
 * 只能加到桌面；锁屏上呈现信息靠的就是这条常驻通知。
 *
 * 重要程度（importance）的关键坑：Android 8+ 的通知渠道一旦创建，
 * App 无法再用代码调高它的重要度（系统只认首次创建值，用户手动改过更不覆盖）。
 * 这里使用 IMPORTANCE_HIGH 并显式声明锁屏公开可见，确保卡片能出现在锁屏，
 * 避免被国产 ROM 归入「静默通知」导致「通知栏有、锁屏没有」。
 */
@Singleton
class LiveUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    companion object {
        private const val CHANNEL_ID = "memonow_live_high"
        private const val TEST_NOTIFICATION_ID = Int.MAX_VALUE - 7
    }

    init { ensureChannel() }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_live_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "暂记卡片的锁屏常驻通知"
                // 渠道层面也显式声明锁屏公开可见，双保险
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    /** 点击通知回到 App（旧版本缺这个，点通知没反应） */
    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 上屏一张卡片（对应「现在就上 / 到点自动上」） */
    fun show(card: Card) {
        if (card.status == CardStatus.DONE) { dismiss(card.id); return }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ActiveCardHolder.current = card

        val (title, big) = contentOf(card)
        val category = when (card.kind) {
            CardKind.TRAIN, CardKind.PARCEL, CardKind.FLIGHT -> NotificationCompat.CATEGORY_TRANSPORT
            else -> NotificationCompat.CATEGORY_STATUS
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_ticket)
            .setContentTitle(title)
            .setContentText(big)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setCategory(category)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)

        runCatching { nm.notify(card.id.toInt(), builder.build()) }
        refreshWidget()
    }

    /** 「关于」页自检：发一条一次性高优先级通知，用来确认锁屏能否显示 */
    fun showTest() {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val msg = "锁屏上能看到这条，说明通知已能正常上屏；看不到请按「关于」页的清单检查系统开关。"
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_ticket)
            .setContentTitle("暂记 · 锁屏显示测试")
            .setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(TEST_NOTIFICATION_ID, n) }
    }

    /** 下屏（取消该卡片的实时活动） */
    fun dismiss(cardId: Long) {
        nm.cancel(cardId.toInt())
        if (ActiveCardHolder.current?.id == cardId) ActiveCardHolder.current = null
        refreshWidget()
    }

    /**
     * 刷新桌面小组件（统一走显式广播）。
     * 2026-11-14：不再直接调 LockScreenWidget.updateWidget —— 小组件已改为自己读磁盘库，
     * 这里只需通知它重绘；广播显式定向到本 App，进程不在时系统会拉起静态 receiver。
     */
    private fun refreshWidget() = WidgetRefresh.request(context)

    private fun contentOf(card: Card): Pair<String, String> = when (card.kind) {
        CardKind.TRAIN -> card.title to buildString {
            append("${card.fields["出发"].orEmpty()} → ${card.fields["到达"].orEmpty()}")
            card.fields["车次"]?.let { append("  $it") }
            card.startAt?.let { append("  ${fmt(it)} 发车") }
        }
        CardKind.FLIGHT -> card.title to buildString {
            append("${card.fields["出发"].orEmpty()} → ${card.fields["到达"].orEmpty()}")
            card.fields["航班号"]?.let { append("  $it") }
            card.startAt?.let { append("  ${fmt(it)} 起飞") }
        }
        CardKind.PARCEL -> card.title to "取件码 ${card.fields["取件码"].orEmpty()} · ${card.fields["地址"].orEmpty()}"
        CardKind.REMINDER -> card.title to "${card.fields["时间"].orEmpty()} ${card.fields["备注"].orEmpty()}"
        else -> card.title to card.fields.entries.joinToString(" · ") { (k, v) -> "$k $v" }
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))
}
