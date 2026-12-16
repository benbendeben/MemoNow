package com.example.memonow.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.memonow.data.CardRepository
import com.example.memonow.display.LiveUpdateManager
import com.example.memonow.model.Card
import com.example.memonow.model.CardStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: CardRepository,
    private val live: LiveUpdateManager
) : ViewModel() {

    val cards: Flow<List<Card>> = repository.cards()

    companion object {
        // 多个 tab 会各自创建 ViewModel，调度恢复只做一次
        private val initialized = AtomicBoolean(false)
    }

    init {
        if (initialized.compareAndSet(false, true)) {
            viewModelScope.launch {
                // 首次启动不再写入示例卡片：空库就是空库，用户自己新建 / 分享 / 确认草稿才有数据。
                // 恢复自动上屏调度 + 注册跨天滚动（未来卡片到期自动进今天）
                repository.rescheduleAll()
            }
        }
    }

    /** 把卡片上屏（锁屏实时活动 / 通知）；已完成卡片不允许再上屏，避免「记录」里的卡片复活 */
    fun showCard(card: Card) {
        if (card.status == CardStatus.DONE) return
        viewModelScope.launch { repository.markShowing(card) }
        live.show(card)
    }

    /** 下屏（取消该卡片的实时活动） */
    fun dismissCard(card: Card) = live.dismiss(card.id)

    /**
     * 上屏 / 下屏 一键切换（对应卡片上的「上屏 / 锁屏显示」↔「已上屏」）。
     * - 当前未上屏 → 上屏并发常驻通知，按钮变「已上屏」；
     * - 当前已上屏 → 取消通知，按钮恢复「上屏 / 锁屏显示」。
     * pinned 状态持久化，重启后仍能记住。
     */
    fun togglePin(card: Card) {
        if (card.status == CardStatus.DONE) return
        if (card.pinned) {
            viewModelScope.launch { repository.clearPin(card) }
            live.dismiss(card.id)
        } else {
            showCard(card)
        }
    }

    /** 主按钮：我已上车 / 我已登机 / 已取这件 / 完成 / 收起… → 进入「记录」 */
    fun complete(card: Card) {
        live.dismiss(card.id)
        viewModelScope.launch { repository.markDone(card) }
    }

    /** 次要按钮：延后展示 / 稍后 → 仍是未完成，留在「事项」 */
    fun snooze(card: Card) {
        live.dismiss(card.id)
        viewModelScope.launch { repository.snooze(card) }
    }

    /** 撤销完成 / 立即恢复延后 */
    fun undo(card: Card) {
        viewModelScope.launch { repository.undo(card) }
    }

    fun deleteCard(card: Card) {
        live.dismiss(card.id)
        viewModelScope.launch { repository.delete(card) }
    }
}
