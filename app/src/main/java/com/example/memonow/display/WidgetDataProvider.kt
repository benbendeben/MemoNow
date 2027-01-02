package com.example.memonow.display

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import com.example.memonow.MainActivity
import com.example.memonow.R
import com.example.memonow.data.AppDatabase
import com.example.memonow.data.toCard
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 桌面小组件的数据源与渲染：把「磁盘库里所有未完成卡片」画成 RemoteViews 快照推给桌面。
 *
 * 【2026-11-14 设计决定 · 勿回退到内存】
 * 旧实现读 ActiveCardHolder.current（进程内单例），进程一被回收就归零，且从不查数据库，
 * 所以桌面永远显示「0 待取件」。本类改为：
 *  - 直接 [AppDatabase.get] 拿 Room 单例（不经过 Hilt / ViewModel / Repository），
 *    静态注册的 BroadcastReceiver 被系统拉起时也能独立读库，与 App 进程内存完全解耦；
 *  - 过滤口径 = [CardStatus.DONE] 之外**全部**未完成卡片（含 SNOOZED），
 *    不按日期过滤：没确认收货就一直挂在桌面，跨天、重启都不移除；
 *  - 移除的唯一条件是 App 里点「已取这件」→ markDone 落库 status=DONE → 刷新时自然消失。
 *  - RemoteViews 是交给桌面的快照，一旦 updateAppWidget 成功，内容就存在桌面上，
 *    不依赖 App 进程存活；后续每次重绘都重新读磁盘，因此「一直显示」成立。
 *
 * 不依赖 Compose：RemoteViews 只支持有限控件与 setInt/setTextViewText 等反射方法，
 * 票券用 XML shape（圆角/存根）+ Bitmap 虚线撕票线近似，颜色跟随系统深浅（values-night）。
 * 主题 18 套色板联动当前未做，见方案页「已知取舍」。
 */
object WidgetDataProvider {

    private const val MAX_ROWS = 6

    private val ROW = intArrayOf(
        R.id.w_row_1, R.id.w_row_2, R.id.w_row_3, R.id.w_row_4, R.id.w_row_5, R.id.w_row_6
    )
    private val TEAR = intArrayOf(
        R.id.w_tear_1, R.id.w_tear_2, R.id.w_tear_3, R.id.w_tear_4, R.id.w_tear_5, R.id.w_tear_6
    )
    private val KIND = intArrayOf(
        R.id.w_kind_1, R.id.w_kind_2, R.id.w_kind_3, R.id.w_kind_4, R.id.w_kind_5, R.id.w_kind_6
    )
    private val NO = intArrayOf(
        R.id.w_no_1, R.id.w_no_2, R.id.w_no_3, R.id.w_no_4, R.id.w_no_5, R.id.w_no_6
    )
    private val TITLE = intArrayOf(
        R.id.w_title_1, R.id.w_title_2, R.id.w_title_3, R.id.w_title_4,
        R.id.w_title_5, R.id.w_title_6
    )
    private val BADGE = intArrayOf(
        R.id.w_badge_1, R.id.w_badge_2, R.id.w_badge_3, R.id.w_badge_4,
        R.id.w_badge_5, R.id.w_badge_6
    )
    private val SUB = intArrayOf(
        R.id.w_sub_1, R.id.w_sub_2, R.id.w_sub_3, R.id.w_sub_4, R.id.w_sub_5, R.id.w_sub_6
    )

    /** 刷新所有已添加的小组件实例。任何读库/系统服务异常都静默降级，不影响桌面已有快照。 */
    suspend fun refreshAll(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val cards = runCatching { load(app) }.getOrDefault(emptyList())
        val awm = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@withContext
        val ids = runCatching {
            awm.getAppWidgetIds(ComponentName(app, LockScreenWidget::class.java))
        }.getOrNull() ?: return@withContext
        if (ids.isEmpty()) return@withContext

        // 颜色一律交给布局 XML + values/values-night 静态解析：
        // 桌面进程按自己的深浅 configuration 统一 inflate 背景与文字，绝不会出现
        // 「背景浅色、文字深色」的错位，也省掉每槽位若干次 setInt 跨进程调用与反射风险。
        // 撕票线是唯一必须在运行时生成的 Bitmap，用中性撕票色即可（宽 2dp，深浅偏差不可见）。
        val tearBmp = tearBitmap(app.getColor(R.color.widget_tear))

        for (id in ids) {
            val rows = rowCount(awm, id).coerceIn(1, MAX_ROWS)
            val rv = runCatching { buildViews(app, cards, rows, tearBmp) }.getOrNull() ?: continue
            runCatching { awm.updateAppWidget(id, rv) }
        }
    }

    /** 唯一数据源：Room 磁盘库。SQL 层已完成过滤与排序，不经过任何内存状态。 */
    private suspend fun load(context: Context): List<Card> =
        AppDatabase.get(context).cardDao().getUnfinished().map { it.toCard() }

    /** 按当前小组件实际高度决定显示几行，避免矮组件被内容撑爆。 */
    private fun rowCount(awm: AppWidgetManager, id: Int): Int {
        val opts = runCatching { awm.getAppWidgetOptions(id) }.getOrNull() ?: return MAX_ROWS
        val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        val h = if (minH > 0) minH else maxH
        if (h <= 0) return MAX_ROWS
        return when {
            h >= 318 -> 6
            h >= 264 -> 5
            h >= 210 -> 4
            h >= 155 -> 3
            h >= 105 -> 2
            else -> 1
        }
    }

    private fun buildViews(
        context: Context,
        cards: List<Card>,
        rows: Int,
        tearBmp: Bitmap
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_ticket)
        rv.setTextViewText(R.id.w_count, "${cards.size} 件未完成")

        val shown = cards.take(rows)
        for (i in ROW.indices) {
            val c = shown.getOrNull(i)
            if (c == null) {
                rv.setViewVisibility(ROW[i], View.GONE)
                continue
            }
            rv.setViewVisibility(ROW[i], View.VISIBLE)
            rv.setImageViewBitmap(TEAR[i], tearBmp)

            rv.setTextViewText(KIND[i], Card.LABELS[c.kind].orEmpty())
            rv.setTextViewText(NO[i], "NO.%04d".format(c.id % 10000L))
            rv.setTextViewText(TITLE[i], c.title)
            rv.setTextViewText(
                BADGE[i],
                "● " + if (c.status == CardStatus.SNOOZED) "已延后" else Card.pendingLabel(c.kind)
            )
            rv.setTextViewText(SUB[i], subOf(c))
        }

        val rest = cards.size - shown.size
        if (rest > 0) {
            rv.setViewVisibility(R.id.w_more, View.VISIBLE)
            rv.setTextViewText(R.id.w_more, "还有 $rest 件 · 点开暂记查看全部")
        } else {
            rv.setViewVisibility(R.id.w_more, View.GONE)
        }
        rv.setViewVisibility(R.id.w_empty, if (cards.isEmpty()) View.VISIBLE else View.GONE)

        // 小组件只读：点整块回 App，确认收货 / 新建 / 修改一律在 App 内完成，避免状态不同步。
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        rv.setOnClickPendingIntent(R.id.w_root, pi)
        return rv
    }

    /** 副行摘要：优先显示取件码/地址等最关键字段，与 App 内通知文案口径一致。 */
    private fun subOf(c: Card): String {
        val keys = when (c.kind) {
            CardKind.PARCEL -> listOf("取件码", "地址", "快递公司")
            else -> Card.FIELD_LABELS[c.kind].orEmpty()
        }
        val parts = keys.mapNotNull { k ->
            c.fields[k]?.takeIf { it.isNotBlank() }?.let { "$k $it" }
        }.ifEmpty {
            c.fields.entries.filter { it.value.isNotBlank() }.map { "${it.key} ${it.value}" }
        }
        return parts.take(2).joinToString(" · ").ifBlank { "点开暂记查看详情" }
    }

    /** 竖向虚线撕票线：RemoteViews 无法画 dash shape，用一张极小的离屏 Bitmap 贴上去。 */
    private fun tearBitmap(color: Int): Bitmap {
        val h = 96
        val bmp = Bitmap.createBitmap(2, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 2f
        }
        var y = 0
        while (y < h) {
            canvas.drawLine(1f, y.toFloat(), 1f, (y + 5).toFloat(), paint)
            y += 10
        }
        return bmp
    }
}
