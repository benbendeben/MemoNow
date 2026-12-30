package com.example.memonow.ui.viewmodel

import android.net.Uri
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.memonow.data.CardRepository
import com.example.memonow.display.LiveUpdateManager
import com.example.memonow.extraction.SmartParser
import com.example.memonow.extraction.TextParser
import com.example.memonow.intake.OcrRecognizer
import com.example.memonow.intake.OcrTextCleaner
import com.example.memonow.model.Card
import com.example.memonow.model.CardEdit
import com.example.memonow.model.CardKind
import com.example.memonow.model.ShowMode
import com.example.memonow.model.TimePrecision
import com.example.memonow.model.formatDateTime
import com.example.memonow.theme.DEFAULT_THEME_ID
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class AddCardViewModel @Inject constructor(
    private val repository: CardRepository,
    private val ocr: OcrRecognizer,
    private val smart: SmartParser,
    private val live: LiveUpdateManager
) : ViewModel() {

    // 默认「快递」：与 HTML 原型 let addKind = "PARCEL" 保持 1:1；
    // 新建卡片最高频场景是快递取件，进来即可粘贴短信识别，不必先切类型。
    private val _kind = mutableStateOf(CardKind.PARCEL)
    val kind: State<CardKind> = _kind

    /**
     * 用户是否在类型网格里手动选过类型。
     * 一旦选过，后续「识别填充 / OCR / 外部文字」都必须按该类型解析，
     * 不得再用自动推断结果覆盖用户的选择（否则字段表会被换成另一种类型的字段）。
     */
    private var kindPinnedByUser = false

    private val _raw = mutableStateOf("")
    val raw: State<String> = _raw

    val fields = mutableStateMapOf<String, String>()

    private val _busy = mutableStateOf(false)
    val busy: State<Boolean> = _busy

    private val _saved = mutableStateOf(false)
    val saved: State<Boolean> = _saved

    private val _message = mutableStateOf<String?>(null)
    val message: State<String?> = _message

    /** 强校验错误提示（B13）：与提示性 message 分离，以错误色展示并阻止保存 */
    private val _error = mutableStateOf<String?>(null)
    val error: State<String?> = _error

    /** 自定义类别入口（B13）：保持 16 类枚举不变，以「提醒」类 + 自定义名称 + 18 色任选实现 */
    private val _customMode = mutableStateOf(false)
    val customMode: State<Boolean> = _customMode
    private val _customName = mutableStateOf("")
    val customName: State<String> = _customName
    private val _customThemeId = mutableStateOf(DEFAULT_THEME_ID)
    val customThemeId: State<String> = _customThemeId
    private var kindBeforeCustom: CardKind = CardKind.PARCEL

    /**
     * 识别失败弹窗。旧版失败只往 [message] 塞一行小字，混在长表单里用户根本看不到，
     * 于是「点了识别填充没反应」。这里单独用一个状态驱动 AlertDialog，明确告知
     * 失败原因与可操作的下一步。识别成功时不弹，只在字段全空 / OCR 失败时弹出。
     */
    data class ParseNotice(val title: String, val body: String)
    private val _notice = mutableStateOf<ParseNotice?>(null)
    val notice: State<ParseNotice?> = _notice
    fun dismissNotice() { _notice.value = null }

    /** 根据原文与卡片类型给出「为什么没识别出」的具体说明，不编造、给可操作建议 */
    private fun failReason(raw: String, kind: CardKind): String {
        val t = raw.trim()
        if (t.length < 6) {
            return "文字太短，没有足够内容用于识别。请粘贴完整的短信或通知原文，再点「识别填充」。"
        }
        val head = when (kind) {
            CardKind.PARCEL ->
                if (Regex("取件|取货|快递|包裹|驿站|代收|提货|自提").containsMatchIn(t))
                    "看到了取件/快递相关文字，但没找到可识别的取件码或地址。"
                else "这段内容没有明显的取件/快递特征。"
            CardKind.TRAIN -> "没有识别出车次、发车时间等信息。"
            CardKind.FLIGHT -> "没有识别出航班号、起飞时间等信息。"
            CardKind.MEAL -> "没有识别出取餐号等信息。"
            else -> "没有从这段文字里识别出可用的结构化字段。"
        }
        return "$head\n\n识别支持粘贴短信/通知原文（如「取件码 1234」「凭 3-3-2457」「取件码(6-6-5164)」）。" +
            "若文字来自带拼音注音的截图，可能已 OCR 成乱码，建议直接粘贴文字；字段也可以直接在下方手动填写。"
    }

    // ===== 修改卡片（编辑态）=====
    private val _isEditing = mutableStateOf(false)
    val isEditing: State<Boolean> = _isEditing
    private var editId: Long? = null
    private var editingOriginal: Card? = null
    /** 载入时回显到「到期日」输入框的值，用来判断用户是否改动过 */
    private var initialDueText = ""
    /** 载入时本类「时间字段」的原值，用来判断用户是否重选过时间（改了才同步 startAt） */
    private var initialTimeFieldValue: String? = null

    /**
     * 到期日（yyyy-MM-dd）。留空 = 长期有效 → 一直在「今天」；
     * 填今天 → 自动进「今天」；填未来 → 先放「事项」，到当天自动进「今天」。
     */
    private val _dueText = mutableStateOf("")
    val dueText: State<String> = _dueText
    fun setDueText(v: String) { _dueText.value = v; _error.value = null }

    // 双路校验推断出的时间（仅新建时作为最后兜底）
    private var pickedTime: Long? = null

    /** 从列表点「修改」进入：读回原卡片、回显全部字段与到期日，并锁定类型 */
    fun loadForEdit(id: Long) {
        if (editId == id) return
        viewModelScope.launch {
            val card = repository.getById(id) ?: run {
                _message.value = "这张卡片已不存在，可能已被删除"
                return@launch
            }
            editId = id
            editingOriginal = card
            _isEditing.value = true
            // 编辑态一律视为「用户已确认类型」：重新识别只补字段，不把类型和字段表换掉
            kindPinnedByUser = true
            _kind.value = card.kind
            // 按类型声明顺序铺字段，再补上原卡片里多出来的键，保证已存内容一个不丢
            fields.clear()
            val declared = Card.FIELD_LABELS[card.kind].orEmpty()
            declared.forEach { fields[it] = card.fields[it].orEmpty() }
            card.fields.keys.filter { it !in declared }.forEach { fields[it] = card.fields[it].orEmpty() }
            _raw.value = ""
            pickedTime = null
            _error.value = null
            initialDueText = CardEdit.formatDue(card.startAt)
            _dueText.value = initialDueText
            // 用字段表铺好之后的规范化值（空串而非 null），保证与 save() 里的比较口径一致
            initialTimeFieldValue = Card.timeFieldOf(card.kind)?.let { fields[it].orEmpty() }
            val custom = card.fields["自定义类别"].orEmpty()
            _customMode.value = custom.isNotBlank()
            _customName.value = custom.take(10)
            _customThemeId.value = card.themeId
            _message.value = "只改需要更正的内容即可；保存后原状态、完成记录与创建时间都会保留"
        }
    }

    fun initFrom(text: String?) {
        if (editId != null) return
        val t = text?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        if (!t.isNullOrBlank()) {
            _raw.value = t
            autoDetect()
        }
    }

    fun initFromImage(uri: String?) {
        if (editId != null) return
        val u = uri?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        u?.let { viewModelScope.launch { processImage(Uri.parse(it)) } }
    }

    fun setKind(k: CardKind) {
        // 即使点的是当前已选类型，也视为用户明确确认过，必须锁定
        if (_customMode.value) {
            _customMode.value = false
            _customName.value = ""
        }
        kindPinnedByUser = true
        if (k == _kind.value) return
        _kind.value = k
        resetFields()
        _error.value = null
    }

    fun setCustomMode(enabled: Boolean) {
        if (enabled == _customMode.value) return
        _error.value = null
        if (enabled) {
            kindBeforeCustom = _kind.value
            _customMode.value = true
            kindPinnedByUser = true
            _kind.value = CardKind.REMINDER
            resetFields()
        } else {
            _customMode.value = false
            _customName.value = ""
            _kind.value = kindBeforeCustom
            resetFields()
        }
    }

    fun setCustomName(v: String) { _customName.value = v.take(10); _error.value = null }
    fun setCustomThemeId(id: String) { _customThemeId.value = id; _error.value = null }

    private fun resetFields() {
        fields.clear()
        Card.FIELD_LABELS[_kind.value]?.forEach { fields[it] = "" }
    }

    fun setRaw(t: String) { _raw.value = t; _error.value = null }
    fun updateField(label: String, v: String) { fields[label] = v; _error.value = null }

    /**
     * 把识别结果写入字段表。
     * 编辑态只覆盖「识别到的非空值」，绝不清空用户手工改好的其它字段；
     * 新建态沿用原行为：先重置字段表再全量填充。
     */
    private fun applyParsedFields(newFields: Map<String, String>) {
        if (_isEditing.value) {
            newFields.forEach { (k, v) -> if (fields.containsKey(k) && v.isNotBlank()) fields[k] = v }
        } else {
            resetFields()
            newFields.forEach { (k, v) -> if (fields.containsKey(k)) fields[k] = v }
        }
    }

    /** 纯正则即时填充（无网络/无模型也可）。用户手动选过类型时锁定该类型 */
    fun runParse() {
        if (_raw.value.isBlank()) { _message.value = "请先粘贴或输入文字"; return }
        val r = smart.regexOnly(_raw.value, if (kindPinnedByUser) _kind.value else null)
        if (!kindPinnedByUser) _kind.value = r.kind
        applyParsedFields(r.fields)
        pickedTime = r.startAt
        if (fields.any { it.value.isNotBlank() }) {
            _message.value = "已尝试自动填充，请核对"
            _notice.value = null
        } else {
            _message.value = "未识别到字段，可手动填写"
            _notice.value = ParseNotice("未识别出可用字段", failReason(_raw.value, _kind.value))
        }
    }

    /** 双路校验：正则 + 本机语义片段。仅当用户未手动选过类型时才允许自动推断 */
    fun autoDetect() {
        if (_raw.value.isBlank()) return
        _busy.value = true
        viewModelScope.launch {
            try {
                val r = smart.smart(_raw.value, if (kindPinnedByUser) _kind.value else null)
                if (!kindPinnedByUser) _kind.value = r.kind
                applyParsedFields(r.fields)
                pickedTime = r.startAt
                val ok = fields.any { it.value.isNotBlank() }
                val base = if (ok) "已自动识别并填充，请核对" else "未识别到字段，可手动填写"
                _message.value = if (r.hints.isNotEmpty()) "$base\n" + r.hints.joinToString("；") else base
                if (ok) {
                    _notice.value = null
                } else {
                    _notice.value = ParseNotice("未自动识别出字段", failReason(_raw.value, _kind.value))
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun processImage(uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val text = ocr.recognize(uri)
                _raw.value = text
                if (OcrTextCleaner.isGarbled(text)) {
                    // 拼音注音体：汉字在 OCR 阶段就被认成形近乱码，规则层无法还原，
                    // 字段全空是预期。明确告知原因与可操作的替代通道，别让用户对着
                    // 一框乱码和「未识别到字段」干瞪眼。
                    _notice.value = ParseNotice(
                        "截图文字是乱码",
                        "这张截图带「汉字拼音注音」，本机 OCR 把汉字读成了乱码，无法自动填字段。\n" +
                            "请关掉手机上的拼音注音显示后重新截图；或直接粘贴短信原文" +
                            "（新到的快递短信会自动进收件箱，不必截图识别）。"
                    )
                } else {
                    autoDetect()
                }
            } catch (e: Exception) {
                _notice.value = ParseNotice("识别失败", "OCR 失败：${e.message}")
            } finally {
                _busy.value = false
            }
        }
    }

    /** 保存前强校验（B13）：空标题 / 超长文本 / 非法时间一律拦截并给出具体错误 */
    private fun validate(filled: Map<String, String>): String? {
        if (_raw.value.length > 2000) return "粘贴原文最多 2000 字，请精简后再试"
        if (_customMode.value && _customName.value.isBlank()) return "请填写自定义类别名称"
        val title = if (_customMode.value) _customName.value.trim() else deriveTitle(filled)
        if (title.isBlank()) return "卡片标题不能为空，请填写类别名称或至少一个字段"
        if (title.length > 20) return "标题最多 20 个字，当前 ${title.length} 个字"
        if (filled.isEmpty()) return "请至少填写一个字段"
        val codeKeys = setOf("取件码", "取餐号", "车次", "航班号", "检票口", "登机口")
        for ((k, v) in filled) {
            val maxLen = if (k in codeKeys) 20 else 60
            if (v.length > maxLen) return "「$k」最多 $maxLen 个字，请精简后再保存"
            if (Card.isTimeField(k) && TextParser.parseTime(v) == null)
                return "「$k」时间格式不正确，请点开重新选择"
        }
        val due = _dueText.value.trim()
        if (due.isNotEmpty() && CardEdit.parseDue(due) == null)
            return "到期日格式应为 yyyy-MM-dd，请点开重新选择"
        return null
    }

    fun save() {
        val filled = fields.filterValues { it.isNotBlank() }
        val err = validate(filled)
        if (err != null) {
            _error.value = err
            return
        }
        _error.value = null

        // 自定义类别仍以 16 类内的「提醒」存储，名称与所选主题色落到卡片上
        val savedKind = if (_customMode.value) CardKind.REMINDER else _kind.value
        val savedFields = if (_customMode.value) filled + ("自定义类别" to _customName.value.trim()) else filled
        val savedTitle = if (_customMode.value) _customName.value.trim() else deriveTitle(filled)
        val savedThemeId = if (_customMode.value) _customThemeId.value else Card.themeIdFor(savedKind)

        // 四入口统一时间优先级：本类时间字段 > 到期日 > 识别兜底，
        // 修复「到期日 > 时间字段」导致同时填写时用户输入的时间被覆盖（B01）。
        val tfLabel = Card.timeFieldOf(savedKind)
        val tfValue = tfLabel?.let { savedFields[it] }
        val tfMs = TextParser.parseTime(tfValue)

        // ===== 修改已有卡片：只改可编辑项，其余原样保留 =====
        val original = editingOriginal
        if (original != null) {
            val dueChanged = _dueText.value.trim() != initialDueText.trim()
            val tfChanged = !tfValue.isNullOrBlank() && tfValue != initialTimeFieldValue
            val finalFields = savedFields.toMutableMap()
            val startAt = when {
                // 用户重选了本类时间字段：直接采用新时间（含日期与时分秒）
                tfChanged && tfMs != null -> tfMs
                // 用户改了到期日：若本类有时间字段，同步字段日期但保留原时分，避免两处时间冲突
                dueChanged -> {
                    val dueMs = CardEdit.parseDue(_dueText.value)
                    when {
                        dueMs == null -> tfMs
                        tfMs != null && tfLabel != null -> {
                            val prec = Card.timePrecision(tfLabel) ?: TimePrecision.MINUTE
                            val clock = SimpleDateFormat(
                                if (prec == TimePrecision.SECONDS) "HH:mm:ss" else "HH:mm",
                                Locale.CHINA
                            ).format(Date(tfMs))
                            val merged = formatDateTime(dueMs, TimePrecision.DATE) + " " + clock
                            finalFields[tfLabel] = merged
                            TextParser.parseTime(merged)
                        }
                        else -> CardEdit.resolveStartAt(original.startAt, _dueText.value, initialDueText)
                    }
                }
                // 未改到期日也未改时间字段：时间字段仍优先，保证与新建/草稿/短信一致
                tfMs != null -> tfMs
                else -> CardEdit.resolveStartAt(original.startAt, _dueText.value, initialDueText)
            }
            val updated = CardEdit.build(
                original = original,
                kind = savedKind,
                title = savedTitle,
                fields = finalFields,
                startAt = startAt
            ).let {
                // 编辑原有自定义类不覆盖已存主题；仅新建自定义类别时应用所选主题
                if (_customMode.value && original.fields["自定义类别"].isNullOrBlank())
                    it.copy(themeId = savedThemeId) else it
            }
            viewModelScope.launch {
                repository.update(updated)
                // 正在上屏（pinned）的卡片内容改了，通知与锁屏小组件同步刷新（同 id 覆盖，不会多出一条）
                if (original.pinned) live.show(updated)
                _saved.value = true
            }
            return
        }

        // ===== 新建卡片 =====
        val startAt = tfMs ?: CardEdit.parseDue(_dueText.value) ?: pickedTime
        val card = Card(
            kind = savedKind,
            title = savedTitle,
            fields = savedFields,
            startAt = startAt,
            showMode = ShowMode.AUTO,
            themeId = savedThemeId
        )
        viewModelScope.launch {
            repository.add(card)
            _saved.value = true
        }
    }

    /** 标题推导入口统一交给纯逻辑层，保证 16 类在新建/编辑两条路径行为一致、可回归 */
    private fun deriveTitle(filled: Map<String, String>): String =
        CardEdit.deriveTitle(_kind.value, filled)
}
