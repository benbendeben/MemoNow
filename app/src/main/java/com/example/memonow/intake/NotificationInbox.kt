package com.example.memonow.intake

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * 收件箱：通知监听 / 截屏监听写入，UI 读取。
 * 内存 StateFlow 供界面即时刷新，同时异步落盘到 App 私有 JSON，进程重启后恢复待确认草稿。
 *
 * 注意：写入方是 NotificationListenerService 回调与 FileObserver 协程，可能并发到达，
 * 因此统一用 update {} 做原子读改写，避免多个来源互相覆盖导致条目丢失。
 */
object NotificationInbox {
    private val _items = MutableStateFlow<List<CapturedItem>>(emptyList())
    val items: StateFlow<List<CapturedItem>> = _items.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 每次变更自增：只有最新版本允许落盘，旧快照晚到也不会把新数据覆盖回去。 */
    private val saveVersion = AtomicLong(0)

    /** 由 MemoNowApplication.onCreate 调用，必须早于任何 add */
    fun attach(context: Context) {
        appContext = context.applicationContext
        _items.value = InboxStore.load(context.applicationContext)
    }

    fun add(item: CapturedItem) {
        // 5 秒内同来源同内容去重，避免通知连发刷屏；时间差限定在 0..5000，
        // 避免时钟回拨 / 条目回填时把新旧条目误判成重复而删掉。
        _items.update { current ->
            val deduped = current.filterNot {
                it.source == item.source && it.text == item.text &&
                    item.stamp - it.stamp in 0..5000
            }
            (deduped + item).takeLast(100)
        }
        persist()
    }

    /** 自动识别完成后回填草稿字段（不会写入卡片表） */
    fun update(item: CapturedItem) {
        _items.update { list -> list.map { if (it.id == item.id) item else it } }
        persist()
    }

    /**
     * 正文级查重：收件箱里是否已有完全相同正文的条目。
     * 仅供通知服务重连补抓使用——老通知可能已入库，避免重复塞进收件箱刷屏。
     */
    fun containsText(text: String): Boolean =
        text.isNotBlank() && _items.value.any { it.text == text }

    fun remove(id: String) {
        _items.update { list -> list.filter { it.id != id } }
        persist()
    }

    fun clear() {
        _items.value = emptyList()
        persist()
    }

    private fun persist() {
        val ctx = appContext ?: return
        val snapshot = _items.value
        val version = saveVersion.incrementAndGet()
        io.launch {
            // 通知 / 截屏 / UI 确认可能同时触发写盘：只让最后一次变更落盘，
            // 配合 InboxStore 的 @Synchronized + 原子替换，杜绝半截 JSON 与旧数据回退。
            if (version == saveVersion.get()) InboxStore.save(ctx, snapshot)
        }
    }
}
