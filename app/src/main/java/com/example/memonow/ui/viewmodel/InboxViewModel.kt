package com.example.memonow.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.memonow.data.CardRepository
import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.CapturedItem
import com.example.memonow.intake.NotificationInbox
import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import com.example.memonow.model.ShowMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repository: CardRepository
) : ViewModel() {

    val items: StateFlow<List<CapturedItem>> = NotificationInbox.items

    fun remove(id: String) = NotificationInbox.remove(id)
    fun clear() = NotificationInbox.clear()

    /**
     * 「确认入库」——整条链路里唯一真正写卡片表的地方。
     * 写入后按到期时间自动归集：今天 / 长期 → 今天，未来 → 事项（到当天自动进今天）。
     */
    fun confirm(item: CapturedItem) {
        val fields = item.fields.filterValues { it.isNotBlank() }
        if (fields.isEmpty()) return
        viewModelScope.launch {
            // 旧草稿里可能存着已下线类型名；用安全解析回落，避免 valueOf 抛异常。
            val kind = Card.kindOf(item.kind)
            // 与后端 SmartParser / SmsIntake 共用同一套时间键（Card.TIME_KEYS == TextParser.TIME_KEYS），
            // 并复用 TextParser.resolveStartAt 做「纯 HH:mm + 原文日期」合成，四入口 startAt 一致。
            // 快递类统一走 CardEdit.deriveTitle（快递公司名，识别不到显示「快递」），
            // 与新建 / 修改页 / 短信实时入库三条链路一致，避免权限被拒走草稿时标题又变回取件码；
            // 其余 15 类保持原逻辑不变。
            val title = if (kind == CardKind.PARCEL) {
                CardEdit.deriveTitle(kind, fields)
            } else {
                fields["取件码"] ?: fields["取餐号"] ?: fields["车次"] ?: fields["航班号"]
                    ?: fields.values.firstOrNull()?.take(24)
                    ?: Card.LABELS[kind].orEmpty()
            }
            repository.add(
                Card(
                    kind = kind,
                    title = title,
                    fields = fields,
                    startAt = TextParser.resolveStartAt(fields, item.text.ifBlank { item.ocrText }),
                    showMode = ShowMode.AUTO,
                    // 按类别自动匹配 16 类主题色，与新建入口保持一致
                    themeId = Card.themeIdFor(kind)
                )
            )
            NotificationInbox.remove(item.id)
        }
    }
}
