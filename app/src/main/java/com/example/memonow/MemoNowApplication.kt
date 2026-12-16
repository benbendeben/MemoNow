package com.example.memonow

import android.app.Application
import com.example.memonow.display.WidgetRefresh
import com.example.memonow.intake.NotificationInbox
import com.example.memonow.intake.ScreenshotObserver
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MemoNowApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 先恢复上次未确认的草稿，再启动捕获，避免新条目覆盖持久化内容
        NotificationInbox.attach(this)
        // P8：启动截屏目录监听（仅本机，公共 Pictures/Screenshots）
        ScreenshotObserver.start(this)
        // 2026-11-14：冷启动把桌面小组件刷成磁盘库的最新状态。
        // 小组件自己读 Room（不依赖 Hilt/进程内存），这一步只负责触发一次重绘。
        WidgetRefresh.request(this)
    }
}
