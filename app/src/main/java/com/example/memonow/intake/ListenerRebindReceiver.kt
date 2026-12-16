package com.example.memonow.intake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 通知监听服务的「开机 / 解锁 / 本 App 升级」重绑接收器。
 *
 * 背景：NotificationListenerService 与系统的绑定并非永久——系统回收、手机重启、
 * 尤其是**覆盖安装新版本**（用户反馈的 v0.8→v0.9 场景）都会让绑定断开，
 * 而系统「通知使用权」开关仍显示开启（开关状态 ≠ 实际连接状态），于是表现为
 * 「权限都开着却收不到短信」。参考 parcel 的 BootReceiver，用系统广播主动重绑根治。
 *
 * 触发时机：
 *  - BOOT_COMPLETED：开机完成
 *  - USER_UNLOCKED：用户解锁（直接启动 / 多用户场景）
 *  - MY_PACKAGE_REPLACED：本 App 覆盖安装完成（最关键，直接对应用户反馈场景）
 *
 * 仅在用户已开通知使用权时才请求重绑——用户主动关闭时不对抗其选择。
 * 真正读取通知内容的入口（onNotificationPosted / onListenerConnected）另有隐私同意门禁，
 * 本接收器只请求「重新绑定」，不读取任何通知文字。
 */
class ListenerRebindReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (NotificationListener.isEnabled(context)) {
                    // 对齐 parcel 的 BootReceiver：先组件翻转强制重绑，再补 rebind，
                    // 同时排上 15 分钟健康自检（进程被杀后冷启动也会重新排）。
                    NotificationListener.toggleComponent(context)
                    NotificationListener.rebind(context)
                    NotificationListener.scheduleHealthCheck(context)
                }
            }
        }
    }
}
