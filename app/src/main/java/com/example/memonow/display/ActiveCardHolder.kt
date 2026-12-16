package com.example.memonow.display

import com.example.memonow.model.Card

/**
 * 当前「上屏」的卡片引用，仅供 [LiveUpdateManager] 的常驻通知链路内部使用。
 *
 * 2026-11-14：桌面小组件**已不再读取这里**。旧实现把它当小组件数据源，
 * 纯内存持有、进程被杀就归零，导致桌面显示「0 待取件」。
 * 现在小组件由 [WidgetDataProvider] 直接读 Room 磁盘库，与本单例彻底解耦；
 * 这里保留只是因为 LiveUpdateManager.show/dismiss 仍用它判断当前通知对应哪张卡。
 */
object ActiveCardHolder {
    var current: Card? = null
}
