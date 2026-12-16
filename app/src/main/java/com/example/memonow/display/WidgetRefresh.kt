package com.example.memonow.display

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 桌面小组件的统一刷新入口。
 *
 * 设计要点（2026-11-14）：
 *  - 小组件的数据源是 Room 磁盘库，不是进程内存；任何一次数据变更都要让桌面重新推一次快照。
 *  - Android 8+ 限制隐式广播：这里用 [Intent.setComponent] 显式定向到本 App 自己的 receiver，
 *    既能唤醒静态注册的 [LockScreenWidget]（App 进程不在时广播会把它拉起），
 *    又不会把刷新能力暴露给第三方（receiver 仍是 android:exported=false）。
 *  - [scope] 是应用级 IO 作用域，供 BroadcastReceiver 的 goAsync 协程使用；
 *    BroadcastReceiver 没有 viewModelScope/lifecycleScope，必须自带作用域。
 *
 * 触发点：CardRepository 的所有写操作、LiveUpdateManager 的上/下屏、
 * SmsReceiver 经 addFromSms 入库、Application 冷启动、系统开机与应用升级、系统定时兜底。
 */
object WidgetRefresh {

    const val ACTION = "com.example.memonow.action.WIDGET_REFRESH"

    /** MIUI 等 ROM 在桌面重建时会额外发这条，参考项目 shareven/parcel 也做了兼容。 */
    const val MIUI_ACTION = "miui.appwidget.action.APPWIDGET_UPDATE"

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun request(context: Context) {
        val app = context.applicationContext
        runCatching {
            app.sendBroadcast(
                Intent(ACTION).setComponent(ComponentName(app, LockScreenWidget::class.java))
            )
        }
    }
}
