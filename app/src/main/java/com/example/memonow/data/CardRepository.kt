package com.example.memonow.data

import android.content.Context
import com.example.memonow.display.WidgetRefresh
import com.example.memonow.intake.SmsIntake
import com.example.memonow.model.Card
import com.example.memonow.model.CardStatus
import com.example.memonow.model.DEFAULT_SNOOZE_MS
import com.example.memonow.schedule.CardScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CardRepository @Inject constructor(
    private val dao: CardDao,
    private val scheduler: CardScheduler,
    @ApplicationContext private val context: Context
) {

    /**
     * 每次写库后通知桌面小组件重绘。小组件自己读磁盘库，这里只发一条显式广播，
     * 广播显式定向到本 App 的静态 receiver，即使 App 进程不在也能被拉起。
     * 2026-11-14：覆盖新建 / 短信入库 / 修改 / 删除 / 确认收货 / 延后 / 撤销 / 上下屏。
     */
    private fun notifyWidget() = WidgetRefresh.request(context)

    fun cards(): Flow<List<Card>> =
        dao.observeAll().map { list -> list.map { it.toCard() } }

    /** 修改卡片：按 id 读回原卡片，编辑页据此回显字段与到期日 */
    suspend fun getById(id: Long): Card? = dao.getById(id)?.toCard()

    suspend fun add(card: Card): Long {
        val id = dao.insert(card.toEntity())
        scheduler.schedule(card.copy(id = id))
        notifyWidget()
        return id
    }

    /** 进程内串行化短信入库，配合 CardDao 事务保证同一 dedupeKey 并发只写一条 */
    private val smsIngestLock = Mutex()

    /**
     * 短信实时入库（2026-11-13）：与通知栏草稿共用 [SmsIntake] 的纯逻辑，不做第二套解析。
     * 只有「取件类 + 有取件码」才会直接写正式卡片；其余返回 null，交给草稿链路。
     * 去重口径：同取件码 + 同地址 + 同一天视为同一条短信，避免广播重发 / 短信重发产生两张卡。
     * 并发安全：Mutex 串行化 + Room @Transaction 内查重插入（跨进程也由 SQLite 事务保证）。
     * @return 成功入库的卡片；解析失败或重复时返回 null。
     */
    suspend fun addFromSms(text: String): Card? = smsIngestLock.withLock {
        val card = SmsIntake.parse(text) ?: return@withLock null
        val key = SmsIntake.dedupeKey(card.fields, card.createdAt)
        val cal = Calendar.getInstance().apply { timeInMillis = card.createdAt }
        val dayStart = cal.apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayEnd = dayStart + 24L * 60 * 60 * 1000
        val id = dao.insertIfNoSmsDuplicate(card.toEntity(), key, dayStart, dayEnd)
            ?: return@withLock null
        val saved = card.copy(id = id)
        scheduler.schedule(saved)
        notifyWidget()
        saved
    }

    suspend fun update(card: Card) {
        dao.update(card.toEntity())
        scheduler.schedule(card)
        notifyWidget()
    }

    suspend fun delete(card: Card) {
        scheduler.cancel(card.id)
        dao.delete(card.toEntity())
        notifyWidget()
    }

    /** 点「我已上车 / 我已登机 / 已取这件 / 完成 / 收起…」→ 进入「记录」 */
    suspend fun markDone(card: Card) {
        val finished = card.copy(
            status = CardStatus.DONE,
            done = true,
            doneAt = System.currentTimeMillis(),
            snoozeUntil = null,
            pinned = false
        )
        dao.update(finished.toEntity())
        scheduler.cancel(card.id)
        notifyWidget()   // 确认收货 → status=DONE 落库 → 小组件重绘时该条消失
    }

    /** 点「延后展示 / 稍后」→ 仍是未完成，留在「事项」 */
    suspend fun snooze(card: Card, durationMs: Long = DEFAULT_SNOOZE_MS) {
        val until = System.currentTimeMillis() + durationMs
        val snoozed = card.copy(status = CardStatus.SNOOZED, snoozeUntil = until, pinned = false)
        dao.update(snoozed.toEntity())
        scheduler.schedule(snoozed)
        notifyWidget()   // 延后仍是未完成，留在小组件上（徽标变「已延后」）
    }

    /** 撤销完成 / 立即恢复延后：回到待展示，按日期自动回到今天或事项 */
    suspend fun undo(card: Card) {
        val pending = card.copy(
            status = CardStatus.PENDING,
            done = false,
            doneAt = null,
            snoozeUntil = null,
            pinned = false
        )
        dao.update(pending.toEntity())
        scheduler.schedule(pending)
        notifyWidget()
    }

    /**
     * 上屏 = 显示常驻通知 + 标记已上屏，不改生命周期状态。
     * 旧实现无条件把 status 改成 SHOWING、并清空 snoozeUntil，导致：
     *  - 「记录」里已完成的卡片被点一次上屏就复活成待展示；
     *  - 「事项」里已延后的卡片被点一次上屏就丢掉延后状态。
     * 只有「待展示」才推进为「正在请求展示」，其余状态一律原样保留。
     */
    suspend fun markShowing(card: Card) {
        if (card.status == CardStatus.DONE) return // 数据层兜底：已完成卡片永久禁止复活
        val nextStatus = if (card.status == CardStatus.PENDING) CardStatus.SHOWING else card.status
        dao.update(card.copy(status = nextStatus, pinned = true).toEntity())
        notifyWidget()
    }

    /** 冷启动恢复：通知不跨进程/重启保留，把仍标记「已上屏」的卡片重新发一遍，避免「按钮显示已上屏却没有通知」 */
    suspend fun pinnedCards(): List<Card> =
        dao.getAll().map { it.toCard() }.filter { it.pinned && it.status != CardStatus.DONE }

    /** 下屏：取消常驻通知的持久化标记；仅把「正在请求展示」退回「待展示」，不动其它状态 */
    suspend fun clearPin(card: Card) {
        dao.update(card.copy(pinned = false, status = if (card.status == CardStatus.SHOWING) CardStatus.PENDING else card.status).toEntity())
        notifyWidget()
    }

    /** 启动时全量重排，恢复因重启丢失的调度，并注册跨天滚动 */
    suspend fun rescheduleAll() {
        val list = dao.getAll().map { it.toCard() }
        scheduler.rescheduleAll(list)
        // 每天 0:05：把「到期日变成今天」的卡片自动上屏并进入「今天」
        scheduler.scheduleDailyRollover()
    }

    // 【设计决定 · 勿回退】App 首次启动不预置任何示例卡片。
    // 旧版 seedSamples() 会在数据库为空时写入一批演示卡，用户把卡片删光后重启又会被重新塞回，
    // 与「只记自己的事」冲突。真实数据一律来自用户新建 / 系统分享 / 通知草稿确认入库。
    // 对应地，HomeViewModel 不再调用 seedSamples()，CardDao 的 COUNT 查询也已移除。
}
