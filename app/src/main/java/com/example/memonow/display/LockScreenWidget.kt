package com.example.memonow.display

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch

/**
 * 桌面小组件（同时可添加到锁屏页，widgetCategory = home_screen|keyguard）。
 *
 * 【2026-11-14 重写 · 数据源改为磁盘库】
 * 旧版读 ActiveCardHolder.current 内存单例，进程被回收就显示占位文案「0 待取件」，
 * 且 updatePeriodMillis=0 从不刷新。现在：
 *  - 每次重绘都由 [WidgetDataProvider] 直接读 Room 磁盘库里的所有未完成卡片；
 *  - 用 [goAsync] + IO 协程读库，避免在主线程阻塞（ANR）和 receiver 被提前回收；
 *  - 数据变更、开机、应用升级、系统定时兜底、MIUI 桌面重建都会触发重绘；
 *  - RemoteViews 快照交给桌面后即独立于 App 进程，退出/杀进程/重启都不会丢失。
 *
 * 小组件只读，点击进 App；「确认收货」在 App 内完成后由广播触发本组件重绘，
 * 那条卡片自然从 status != DONE 的结果里消失。
 */
class LockScreenWidget : AppWidgetProvider() {

    /** 系统/自定义广播统一入口。非重绘类生命周期回调交给父类处理。 */
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WidgetRefresh.ACTION,
            WidgetRefresh.MIUI_ACTION,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refreshAsync(context)
            else -> super.onReceive(context, intent)
        }
    }

    /** 首次添加、系统定时兜底（updatePeriodMillis）、桌面重建时由父类分发到这里。 */
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) = refreshAsync(context)

    /** 第一个实例被添加：立刻推一次快照，不等系统定时。 */
    override fun onEnabled(context: Context) = refreshAsync(context)

    /** 用户拉伸小组件：重新按新高度算显示行数。 */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) = refreshAsync(context)

    private fun refreshAsync(context: Context) {
        // goAsync() 每次 onReceive 只能取一次（内部取出后置空），做空值防御避免 NPE。
        val pending = goAsync() ?: return
        WidgetRefresh.scope.launch {
            try {
                WidgetDataProvider.refreshAll(context.applicationContext)
            } catch (_: Throwable) {
                // 读库/系统服务异常一概静默降级：桌面保留上一次快照，绝不因刷新失败清空白
            } finally {
                runCatching { pending.finish() }
            }
        }
    }
}
