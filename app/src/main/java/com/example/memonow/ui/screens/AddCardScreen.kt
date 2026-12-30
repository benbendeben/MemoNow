package com.example.memonow.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.memonow.extraction.TextParser
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import com.example.memonow.model.TimePrecision
import com.example.memonow.model.formatDateTime
import com.example.memonow.theme.THEME_CATALOG
import com.example.memonow.theme.accentFor
import com.example.memonow.ui.cards.categoryIcon
import com.example.memonow.ui.viewmodel.AddCardViewModel
import java.util.Calendar
import java.util.TimeZone

/**
 * 新建 / 修改共用同一张表单。
 * editId > 0 时为「修改卡片」：回显原内容与到期日，保存后原状态、完成记录、创建时间都保留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCardScreen(
    onBack: () -> Unit,
    initialText: String? = null,
    initialImage: String? = null,
    editId: Long = 0L,
    // 从收件箱「识别为卡片」跳转时带来的条目 id：保存成功后回传给调用方移除该草稿。
    // 普通新建 / 修改卡片不传（null），保存成功后不触发移除。
    sourceInboxId: String? = null,
    onSaved: (String?) -> Unit = {},
    viewModel: AddCardViewModel = hiltViewModel()
) {
    val kind by viewModel.kind
    val raw by viewModel.raw
    val busy by viewModel.busy
    val saved by viewModel.saved
    val message by viewModel.message
    val notice by viewModel.notice
    val error by viewModel.error
    val dueText by viewModel.dueText
    val customMode by viewModel.customMode
    val customName by viewModel.customName
    val customThemeId by viewModel.customThemeId

    val editing by viewModel.isEditing
    // 编辑态下 ViewModel 需要读一次数据库，载入完成前不展示空表单，避免误以为内容丢了
    val loading = editId > 0L && !editing

    // 时间类字段：点击后弹出日期/时间选择器，记录当前正在编辑的字段与精度
    var pickerLabel by remember { mutableStateOf<String?>(null) }
    var pickerPrec by remember { mutableStateOf<TimePrecision?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? -> uri?.let { viewModel.processImage(it) } }

    LaunchedEffect(Unit) {
        if (editId > 0L) {
            viewModel.loadForEdit(editId)
        } else {
            viewModel.initFrom(initialText)
            viewModel.initFromImage(initialImage)
        }
    }

    LaunchedEffect(saved) {
        if (saved) {
            // 仅「识别为卡片」路径带来源 id：真正保存成卡片后才让收件箱移除草稿，
            // 中途放弃（按返回）saved 仍为 false，草稿保留。普通新建 sourceInboxId 为 null，不移除。
            onSaved(sourceInboxId)
            onBack()
        }
    }

    // 识别失败弹窗：明确告知「为什么没识别出」及下一步，避免用户以为点了没反应。
    notice?.let { n ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissNotice() },
            title = { Text(n.title) },
            text = { Text(n.body) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissNotice() }) { Text("知道了") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (editId > 0L) "修改卡片" else "新建卡片") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) {
                Text("正在载入卡片…", style = MaterialTheme.typography.bodyMedium)
            } else {
                if (editing) {
                    Text(
                        "只改需要更正的内容即可。保存后卡片的状态、完成记录与创建时间都会保留。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // 类型选择（16 类）：压缩为「单行横向滚动」，组名作分隔标签。
                // 旧版按 5 组纵向铺开占掉大半屏，把「粘贴原文 / 识别填充」挤到首屏之外，
                // 用户要下滑才能用识别功能；横滑一行后识别区稳定落在首屏。
                // 分组顺序仍共用 Card.KIND_GROUPS，避免与关于页漂移。
                Text(
                    "卡片类型（16 类 + 自定义 · 左右滑动查看全部）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Card.KIND_GROUPS.forEachIndexed { index, (groupName, kinds) ->
                        if (index > 0) {
                            Text(
                                "·",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = groupName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        kinds.forEach { k ->
                            FilterChip(
                                selected = !customMode && k == kind,
                                onClick = { viewModel.setKind(k) },
                                leadingIcon = {
                                    Icon(
                                        categoryIcon(k),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(Card.LABELS[k] ?: k.name, maxLines = 1) }
                            )
                        }
                    }
                    Text("·", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // 自定义类别入口：不新增 CardKind，以「提醒」类 + 自定义名称 + 18 色任选等价实现
                    FilterChip(
                        selected = customMode,
                        onClick = { viewModel.setCustomMode(!customMode) },
                        leadingIcon = if (customMode) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text("自定义", maxLines = 1) }
                    )
                }

                if (customMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = viewModel::setCustomName,
                            label = { Text("自定义类别名称（最多 10 字）") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Text(
                            "选择类别主题色（现有 18 种双字主题色）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            THEME_CATALOG.forEach { entry ->
                                FilterChip(
                                    selected = entry.id == customThemeId,
                                    onClick = { viewModel.setCustomThemeId(entry.id) },
                                    leadingIcon = {
                                        androidx.compose.foundation.Canvas(
                                            modifier = Modifier.size(12.dp)
                                        ) { drawCircle(color = accentFor(entry.id)) }
                                    },
                                    label = { Text(entry.name, maxLines = 1) }
                                )
                            }
                        }
                        Text(
                            "自定义类别仍归入 16 类内的「提醒」存储，不改动数据结构；名称显示在票券存根与标题。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 粘贴原始短信 / 通知内容：文案说清用途，纸感底随深浅联动、放大可读
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "粘贴原始短信 / 通知内容",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = raw,
                        onValueChange = viewModel::setRaw,
                        placeholder = {
                            Text(if (editing) "可重新粘贴原文用于识别"
                                 else "例如：中通快递 取件码8-2-6013 地址:幸福路88号中通快递驿站")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Text(
                        "把快递短信、车次通知等原文贴进来，点「识别填充」会自动提取取件码、地址、时间等字段；也可点「选择图片 OCR」从截图里读。带汉字拼音注音的截图会识别成乱码，建议直接粘贴原文。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 操作行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = viewModel::runParse, enabled = !busy) {
                        Text(if (editing) "重新识别" else "识别填充")
                    }
                    Button(onClick = { imagePicker.launch("image/*") }, enabled = !busy) {
                        Text("选择图片 OCR")
                    }
                    if (busy) Text("识别中…", style = MaterialTheme.typography.bodySmall)
                }

                // 动态字段：等宽 2 列网格，标签与输入框上下对齐。
                // 时间字段必须和普通输入框一样拿到 weight(1f)，否则它内部的 fillMaxWidth
                // 会独占整行、把同一行的另一个字段挤没（旧版 bug）。
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    viewModel.fields.toList().chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { (label, value) ->
                                val prec = Card.timePrecision(label)
                                if (prec != null) {
                                    // 时间类字段：点开选时间，不弹键盘
                                    TimeField(
                                        label = label,
                                        value = value,
                                        precision = prec,
                                        onClick = { pickerLabel = label; pickerPrec = prec },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = value,
                                        onValueChange = { viewModel.updateField(label, it) },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // 时间字段的选择器弹窗（点开才出现）
                pickerLabel?.let { lbl ->
                    val prec = pickerPrec ?: TimePrecision.MINUTE
                    // 到期日用「到期日」作为特殊标签：回填到到期日输入框，而非字段表
                    val initial = if (lbl == "到期日") TextParser.parseTime(viewModel.dueText.value) else TextParser.parseTime(viewModel.fields[lbl])
                    DateTimePickerDialog(
                        precision = prec,
                        initialMillis = initial,
                        onDismiss = { pickerLabel = null; pickerPrec = null },
                        onConfirm = { ms ->
                            if (lbl == "到期日") viewModel.setDueText(formatDateTime(ms, TimePrecision.DATE))
                            else viewModel.updateField(lbl, formatDateTime(ms, prec))
                            pickerLabel = null; pickerPrec = null
                        },
                        // 只有「到期日」允许清空：留空即「长期有效」；其余时间字段必须选一个具体时刻
                        onClear = if (lbl == "到期日") {
                            {
                                viewModel.setDueText("")
                                pickerLabel = null; pickerPrec = null
                            }
                        } else null
                    )
                }

                message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                // 到期日决定归属：今天→今天，未来→事项（到当天自动进今天），留空→长期有效
                // 改为点开选日期（仅到天），不弹键盘
                TimeField(
                    label = "到期日（可留空）",
                    value = dueText,
                    precision = TimePrecision.DATE,
                    onClick = {
                        pickerLabel = "到期日"
                        pickerPrec = TimePrecision.DATE
                    }
                )
                Text(
                    "本类时间字段优先决定卡片展示/归属时刻；到期日仅在未填时间字段时生效（改选新日期会同步时间字段的日期并保留时分）。点开日期选「清除」= 长期有效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp, top = 4.dp)
                )

                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                }

                // 保存按钮放在页面内，避免与底部悬浮胶囊导航重叠
                Button(
                    onClick = viewModel::save,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (editing) "保存修改" else "保存卡片")
                }
            }
        }
    }
}

/**
 * 时间类字段在表单里的呈现：像输入框一样的边框框，但不可键盘输入，点击弹选择器。
 * 框内右侧放一个时钟图标，提示「这是时间，点我来选」。
 *
 * [modifier] 由调用方给：在 2 列网格里是 weight(1f)，独占一行时是 fillMaxWidth()。
 * 旧版本写死 fillMaxWidth 且不给 weight，导致和同行普通字段排版冲突。
 */
@Composable
private fun TimeField(
    label: String,
    value: String,
    precision: TimePrecision,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    val hint = when (precision) {
        TimePrecision.DATE -> "点击选择日期"
        TimePrecision.MINUTE -> "点击选择日期时间（到分钟）"
        TimePrecision.SECONDS -> "点击选择日期时间（到秒）"
    }
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (value.isBlank()) hint else value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value.isBlank())
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else
                        MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * 日期 / 时间选择器对话框。
 * - 先选日期，点「下一步」再选时间；精度为「秒」时额外多一个「秒」输入框（0–59），其余只到分钟。
 * - DATE 精度只选日期，一步确认。
 * 选完把毫秒回调出去，由调用方按精度格式化成字符串回填字段。
 *
 * 时区要点：Material3 的 DatePicker 用「UTC 毫秒」表示选中的日期，
 * 若把本地零点的毫秒直接传进去，在 UTC+8 会被当成前一天 16:00 UTC，默认高亮错一天；
 * 回读时同理。因此日期一律在 UTC 日历上取年月日，再与本地时区的时分秒拼回本地时间戳，
 * 保证 formatDateTime / parseTime（都用本地 SimpleDateFormat）时日期不会错位。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimePickerDialog(
    precision: TimePrecision,
    initialMillis: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    /** 非空时在选择器里显示「清除」按钮，用于把到期日改回留空（长期有效） */
    onClear: (() -> Unit)? = null
) {
    val now = System.currentTimeMillis()
    val utc = TimeZone.getTimeZone("UTC")
    // 本地墙钟日历：只用来取「时分秒」的初始值与默认展示的年月日
    val localCal = Calendar.getInstance().apply { timeInMillis = initialMillis ?: now }
    // 把本地年月日搬到 UTC 日历 0 点，作为 DatePicker 的初始选中日期
    val initialUtcDateMillis = Calendar.getInstance(utc).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH), 0, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    var step by remember { mutableStateOf("date") }
    val dateState = rememberDatePickerState(initialSelectedDateMillis = initialUtcDateMillis)
    val timeState = rememberTimePickerState(
        initialHour = localCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = localCal.get(Calendar.MINUTE),
        is24Hour = true
    )
    // 新建（无原值）时秒默认 "00"，不要带上「当前这一秒」这种随机值
    var secText by remember {
        mutableStateOf(
            if (initialMillis != null)
                localCal.get(Calendar.SECOND).toString().padStart(2, '0')
            else "00"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                if (step == "date" && precision != TimePrecision.DATE) {
                    step = "time"
                } else {
                    // 从 UTC 毫秒里取出用户选的年月日
                    val pickedUtc = Calendar.getInstance(utc).apply {
                        timeInMillis = dateState.selectedDateMillis ?: initialUtcDateMillis
                    }
                    // 再与本地时区的时分秒组合，得到本地时间戳
                    val c = Calendar.getInstance().apply {
                        clear()
                        set(
                            pickedUtc.get(Calendar.YEAR),
                            pickedUtc.get(Calendar.MONTH),
                            pickedUtc.get(Calendar.DAY_OF_MONTH), 0, 0, 0
                        )
                    }
                    c.set(Calendar.HOUR_OF_DAY, if (precision == TimePrecision.DATE) 0 else timeState.hour)
                    c.set(Calendar.MINUTE, if (precision == TimePrecision.DATE) 0 else timeState.minute)
                    c.set(
                        Calendar.SECOND,
                        if (precision == TimePrecision.SECONDS)
                            (secText.toIntOrNull() ?: 0).coerceIn(0, 59) else 0
                    )
                    c.set(Calendar.MILLISECOND, 0)
                    onConfirm(c.timeInMillis)
                }
            }) {
                Text(if (step == "date" && precision != TimePrecision.DATE) "下一步" else "确定")
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("取消") }
                if (onClear != null) {
                    TextButton(onClick = onClear) { Text("清除（长期有效）") }
                }
            }
        },
        title = {
            Text(
                when (precision) {
                    TimePrecision.DATE -> "选择日期"
                    TimePrecision.MINUTE -> if (step == "date") "选择日期" else "选择时间（到分钟）"
                    TimePrecision.SECONDS -> if (step == "date") "选择日期" else "选择时间（到秒）"
                }
            )
        },
        text = {
            if (step == "date" || precision == TimePrecision.DATE) {
                DatePicker(state = dateState)
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TimePicker(state = timeState)
                    if (precision == TimePrecision.SECONDS) {
                        OutlinedTextField(
                            value = secText,
                            onValueChange = {
                                secText = it.filter { ch -> ch.isDigit() }.take(2)
                            },
                            label = { Text("秒 (0-59)") },
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }
                }
            }
        }
    )
}
