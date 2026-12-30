package com.example.memonow.ui.cards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import com.example.memonow.theme.LocalTicketPalette
import com.example.memonow.theme.accentFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val STUB_WIDTH = 88.dp
private val NOTCH = 20.dp
/** 票券本体最小高度：保持 140dp 视觉档位，字段增多时按内容自适应撑高、不裁切（B04） */
private val TICKET_HEIGHT = 140.dp
/** 状态胶囊：固定深墨底 + 浅米字，深浅模式与 18 套主题下都保持票券印刷质感（对齐 HTML 预览） */
private val BADGE_BG = Color(0xFF2A2620)
private val BADGE_INK = Color(0xFFEDE7DA)
/** 排版微调：统一的字间距 / 段间距，票券与操作区共用 */
private val VALUE_TRACKING = 0.5.sp
private val BTN_TRACKING = 0.5.sp
private val ROW_MIN = 18.dp

/**
 * 票券式卡片视图：取「电影票 / 车票」的形制 —— 暖白纸面、左侧存根、
 * 竖向撕票虚线、上下齿孔缺口与编号条码。
 * 交互（状态徽标、上屏/下屏、延后、完成、撤销、修改、删除）全部保留。
 * 纸色取自 LocalTicketPalette，随所选主题与深浅模式一并变化。
 */
@Composable
fun CardView(
    card: Card,
    onTogglePin: (Card) -> Unit = {},
    onComplete: (Card) -> Unit = {},
    onSnooze: (Card) -> Unit = {},
    onUndo: (Card) -> Unit = {},
    onEdit: ((Card) -> Unit)? = null,
    onDelete: ((Card) -> Unit)? = null,
    /** 卡片底部虚线：作为整张卡片区域的结束线。列表最后一张传 false，避免多一条悬空的线。 */
    showDivider: Boolean = true
) {
    // 删除二次确认：点「删除」只弹窗，用户点「确定删除」才真正执行 onDelete。
    // 放在共用的 CardView 里，今天 / 事项 / 记录三个界面自动一致生效。
    var showDeleteConfirm by remember { mutableStateOf(false) }
    Column {
        when (card.kind) {
            CardKind.TRAIN -> TrainCard(card)
            CardKind.PARCEL -> ExpressCard(card)
            CardKind.REMINDER -> ReminderCard(card)
            else -> GenericCard(card)
        }
        // 上屏/下屏只保留 togglePin 一条路径，避免 onShow 与 onTogglePin 状态机分叉
        ActionRow(
            card, onTogglePin, onComplete, onSnooze, onUndo, onEdit,
            onDelete = if (onDelete != null) { { _: Card -> showDeleteConfirm = true } } else null
        )
        // 虚线落在「修改 / 删除」下方，隔开下一张卡片（对齐 HTML 预览的 .cardwrap 分隔线）
        if (showDivider) {
            Spacer(Modifier.height(11.dp))
            CardDivider()
        }
    }
    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这张卡片？") },
            text = { Text("删除后不可恢复，确定要删除吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(card)
                }) { Text("确定删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

/** 票券外壳：存根 + 撕票线 + 主券 + 齿孔缺口。各卡片只提供主券里的字段行。
 *  版式保持票券形制（存根、衬线大标题、深色胶囊徽标、齿孔与条码），
 *  但本体改为「最小 140dp + 按内容自适应高度」：存根底色与撕票虚线按实际高度绘制，
 *  多至 6–8 行字段全部完整可见，不再裁切（B04）。类别图标与类别色同步呈现（B11）。 */
@Composable
private fun TicketShell(
    card: Card,
    content: @Composable ColumnScope.() -> Unit
) {
    val pal = LocalTicketPalette.current
    val accent = accentFor(card.themeId)
    val customCategory = card.fields["自定义类别"]?.takeIf { it.isNotBlank() }
    val stubLabel = customCategory ?: Card.LABELS[card.kind].orEmpty()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TICKET_HEIGHT)
                .clip(RoundedCornerShape(14.dp))
                .background(pal.paper)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = TICKET_HEIGHT)
            ) {
                // 存根底色与竖向撕票虚线按票券实际高度绘制，随内容一起延长
                Canvas(modifier = Modifier.matchParentSize()) {
                    val stubPx = STUB_WIDTH.toPx()
                    drawRect(
                        color = pal.stub,
                        topLeft = Offset.Zero,
                        size = Size(stubPx, size.height)
                    )
                    drawLine(
                        color = pal.tear,
                        start = Offset(stubPx - 1.dp.toPx(), 0f),
                        end = Offset(stubPx - 1.dp.toPx(), size.height),
                        strokeWidth = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f), 0f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    // 存根区：类别矢量图标 + 类别名 / 票号 / 密集条码
                    Column(
                        modifier = Modifier
                            .width(STUB_WIDTH)
                            .defaultMinSize(minHeight = TICKET_HEIGHT - 24.dp)
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = categoryIcon(card.kind, customCategory),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = stubLabel,
                            fontFamily = FontFamily.Serif,
                            fontSize = 16.sp,
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.Bold,
                            color = pal.ink,
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "NO." + card.id.toString().padStart(4, '0').takeLast(4),
                            fontSize = 9.sp,
                            letterSpacing = 1.sp,
                            color = pal.soft,
                            maxLines = 1
                        )
                        Barcode(card.id)
                    }

                    // 主券区：标题自适应字号/两行换行；字段区自然铺开、不设固定高度
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 13.dp, vertical = 11.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = card.title,
                                fontFamily = FontFamily.Serif,
                                fontSize = adaptiveTitleSize(card.title),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.sp,
                                color = pal.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusBadge(card)
                        }
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            content()
                        }
                    }
                }
            }
        }
        // 上下齿孔缺口：压在撕票线两端，形成「打孔」观感
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = STUB_WIDTH - NOTCH / 2, y = -(NOTCH / 2))
                .size(NOTCH)
                .clip(CircleShape)
                .background(pal.pageBg)
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = STUB_WIDTH - NOTCH / 2, y = NOTCH / 2)
                .size(NOTCH)
                .clip(CircleShape)
                .background(pal.pageBg)
        )
    }
}

/** 标题字号随字数收缩 + 最多两行，避免「信用卡还款」在 360dp 屏被单行截断 */
private fun adaptiveTitleSize(title: String): TextUnit = when {
    title.length <= 4 -> 28.sp
    title.length <= 7 -> 23.sp
    title.length <= 11 -> 19.sp
    else -> 16.sp
}

/** 存根上的装饰条码：由卡片 id 确定性生成，纯装饰、不含真实编码。 */
@Composable
private fun Barcode(seed: Long) {
    val pal = LocalTicketPalette.current
    Canvas(modifier = Modifier.width(48.dp).height(17.dp)) {
        val bars = 26
        val step = size.width / bars
        for (i in 0 until bars) {
            val w = if (((seed + i.toLong() * 7) % 3) == 0L) 2.0f else 1.1f
            drawRect(
                color = pal.ink,
                topLeft = Offset(i * step + 1f, 0f),
                size = Size(w, size.height)
            )
        }
    }
}

/** 深色胶囊状态徽标：固定深墨底 + 浅米字，18 套主题与深浅模式下都是票券印刷质感。 */
@Composable
private fun StatusBadge(card: Card) {
    val label = when (card.status) {
        CardStatus.PENDING -> Card.pendingLabel(card.kind)
        CardStatus.SHOWING -> "正在请求展示"
        CardStatus.DONE -> Card.doneState(card.kind)
        CardStatus.SNOOZED -> "已延后"
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(BADGE_BG)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Serif,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            color = BADGE_INK,
            maxLines = 1
        )
    }
}

/**
 * 卡片操作区：三行职责分明 —— 状态行 / 主操作(等宽两列) / 修改删除(低调)。
 * 与 HTML 预览同一套排版；所有状态分支、文案与回调均保持不变。
 */
@Composable
private fun ActionRow(
    card: Card,
    onTogglePin: (Card) -> Unit,
    onComplete: (Card) -> Unit,
    onSnooze: (Card) -> Unit,
    onUndo: (Card) -> Unit,
    onEdit: ((Card) -> Unit)?,
    onDelete: ((Card) -> Unit)?
) {
    val pal = LocalTicketPalette.current
    val accent = accentFor(card.themeId)
    val shape = RoundedCornerShape(10.dp)
    // 2026-11-17：操作按钮统一降高到 34dp（原默认 40dp），整张卡片更紧凑
    val actionH = 34.dp
    val snoozeColors = ButtonDefaults.outlinedButtonColors(
        containerColor = pal.stub, contentColor = pal.ink
    )
    val plainColors = ButtonDefaults.outlinedButtonColors(
        containerColor = pal.paper, contentColor = pal.soft
    )
    // 修改 / 删除：像「已取这件」一样带底色，不再是飘着的纯文字按钮；
    // 用低饱和的存根底 + 边框，避免抢主操作的视觉重心。
    val editColors = ButtonDefaults.outlinedButtonColors(
        containerColor = pal.stub, contentColor = pal.ink
    )

    Column(modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)) {
        // ① 状态行：圆点 + 状态文字 + 上屏胶囊
        //    2026-11-17 压缩：按钮统一降高、间距收紧，让整张卡片不再偏高。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.75f))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = statusLine(card),
                fontSize = 11.sp,
                letterSpacing = BTN_TRACKING,
                color = pal.soft,
                modifier = Modifier.weight(1f)
            )
            // 上屏 / 下屏 一键切换：统一走 togglePin，上屏后按钮变「已上屏」，再点取消通知。
            // 「记录」里的已完成卡片不显示该按钮：否则点一次上屏会把 DONE 复活成待展示状态。
            if (card.status != CardStatus.DONE) {
                OutlinedButton(
                    onClick = { onTogglePin(card) },
                    modifier = Modifier.height(28.dp),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, pal.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text(
                        if (card.pinned) "已上屏" else "上屏 / 锁屏显示",
                        fontSize = 10.sp,
                        letterSpacing = BTN_TRACKING
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // ② 主操作：等宽两列，主按钮强调色实心、次按钮描边
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (card.status) {
                CardStatus.DONE -> {
                    OutlinedButton(
                        onClick = { onUndo(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = plainColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("撤销", fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                    OutlinedButton(
                        onClick = {}, enabled = false,
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = editColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text(Card.doneState(card.kind), fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                }
                CardStatus.SNOOZED -> {
                    OutlinedButton(
                        onClick = { onUndo(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = plainColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("立即恢复", fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                    // 完成按钮与其它按钮同款描边样式；按用户要求去掉前面的对勾
                    OutlinedButton(
                        onClick = { onComplete(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = editColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text(Card.doneAction(card.kind), fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                }
                else -> {
                    OutlinedButton(
                        onClick = { onSnooze(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.tear),
                        colors = snoozeColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text(Card.snoozeAction(card.kind), fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                    // 完成按钮与其它按钮同款描边样式；按用户要求去掉前面的对勾
                    OutlinedButton(
                        onClick = { onComplete(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = editColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text(Card.doneAction(card.kind), fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                }
            }
        }

        // ③ 修改 / 删除：与其他操作按钮同款带底色的描边按钮，等宽两列；可空回调避免点了没反应
        //    2026-12-16：上下两行间距由 7dp 加大到 14dp，避免点上面按钮误触到下面按钮
        if (onEdit != null || onDelete != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onEdit != null) {
                    OutlinedButton(
                        onClick = { onEdit(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = editColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("修改", fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                }
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(card) },
                        modifier = Modifier.weight(1f).height(actionH),
                        shape = shape,
                        border = BorderStroke(1.dp, pal.line),
                        colors = editColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("删除", fontSize = 12.sp, letterSpacing = BTN_TRACKING) }
                }
            }
        }
    }
}

/** 卡片区域分隔虚线：随主题/深浅联动的纸感墨线，位于「修改/删除」下方 */
@Composable
private fun CardDivider() {
    val pal = LocalTicketPalette.current
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .height(2.dp)
    ) {
        drawLine(
            color = pal.divider,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = 1.6f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f), 0f)
        )
    }
}

private fun statusLine(card: Card): String = when (card.status) {
    CardStatus.PENDING -> "待展示"
    CardStatus.SHOWING -> "正在请求展示"
    CardStatus.DONE -> "✓ ${Card.doneState(card.kind)}"
    CardStatus.SNOOZED -> "已延后至 ${formatClock(card.snoozeUntil)}"
}

private fun formatClock(ms: Long?): String =
    if (ms == null) "稍后" else SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ms))

@Composable
private fun FieldRow(label: String, value: String) {
    val pal = LocalTicketPalette.current
    val text = value.trim()
    if (text.isBlank()) return
    var expanded by remember(text) { mutableStateOf(false) }
    val expandable = text.length > 9
    // 长值自动降字号 + 最多 2 行，点按可展开全文（B10③）
    val fontSize = when {
        text.length <= 9 -> 16.sp
        text.length <= 18 -> 14.sp
        else -> 12.sp
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN)
            .then(if (expandable) Modifier.clickable { expanded = !expanded } else Modifier),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            letterSpacing = 0.sp,
            color = pal.soft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(64.dp).padding(top = 2.dp)
        )
        Text(
            text,
            fontFamily = FontFamily.Serif,
            fontSize = fontSize,
            letterSpacing = VALUE_TRACKING,
            color = pal.ink,
            maxLines = if (expanded) Int.MAX_VALUE else if (expandable) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** startAt 为空时回退读取时间字段，保证「有效期 / 发车时间」不因历史缺 startAt 而消失（B01 UI） */
private fun effectiveTime(card: Card, vararg keys: String): String? =
    card.startAt?.let { formatTime(it) }
        ?: keys.firstNotNullOfOrNull { k -> card.fields[k]?.trim()?.takeIf { it.isNotEmpty() } }
        ?: Card.timeKeyOf(card.fields)?.let { card.fields[it]?.trim()?.takeIf { it.isNotEmpty() } }

/** 空值跳过拼接：缺「到达」不显示「北京 → 」，缺「车厢」不显示「 车 12 座」（B10④） */
private fun joinRoute(from: String?, to: String?): String {
    val a = from?.trim().orEmpty()
    val b = to?.trim().orEmpty()
    return when {
        a.isNotEmpty() && b.isNotEmpty() -> "$a → $b"
        a.isNotEmpty() -> a
        b.isNotEmpty() -> b
        else -> ""
    }
}

private fun joinCarSeat(car: String?, seat: String?): String {
    val a = car?.trim().orEmpty()
    val b = seat?.trim().orEmpty()
    val carPart = a.takeIf { it.isNotEmpty() }?.let { if (it.endsWith("车")) it else "${it}车" }
    val seatPart = b.takeIf { it.isNotEmpty() }?.let { if (it.endsWith("座")) it else "${it}座" }
    return listOfNotNull(carPart, seatPart).joinToString(" ")
}

@Composable
private fun TrainCard(card: Card) {
    TicketShell(card) {
        FieldRow("车次", card.fields["车次"].orEmpty())
        FieldRow("行程", joinRoute(card.fields["出发"], card.fields["到达"]))
        FieldRow("发车", effectiveTime(card, "发车时间").orEmpty())
        FieldRow("检票口", card.fields["检票口"].orEmpty())
        FieldRow("车厢/座位", joinCarSeat(card.fields["车厢"], card.fields["座位"]))
    }
}

@Composable
private fun ExpressCard(card: Card) {
    TicketShell(card) {
        FieldRow("取件码", card.fields["取件码"].orEmpty())
        // 快递公司名已作为票券大标题（card.title）展示，不再重复列为字段行
        FieldRow("地址", card.fields["地址"].orEmpty())
        FieldRow("有效期至", effectiveTime(card, "有效期").orEmpty())
    }
}

@Composable
private fun ReminderCard(card: Card) {
    TicketShell(card) {
        // 去重：只显示一条有效时间（startAt 优先，回退「时间」字段），不再同时显示「时间」与「提醒于」
        FieldRow("提醒于", effectiveTime(card, "时间").orEmpty())
        FieldRow("备注", card.fields["备注"].orEmpty())
    }
}

/** 通用票券：覆盖三种专属版式之外的类型，逐行列出该类型的字段；
 *  若已有时间字段则不再重复展示 startAt，否则统一展示有效 startAt（B10①）。 */
@Composable
private fun GenericCard(card: Card) {
    TicketShell(card) {
        card.fields.forEach { (k, v) -> if (k != "自定义类别") FieldRow(k, v) }
        val hasTimeField = card.fields.keys.any { k ->
            Card.isDisplayTimeField(k) && !card.fields[k].isNullOrBlank()
        }
        if (card.startAt != null && !hasTimeField) {
            FieldRow("时间", formatTime(card.startAt))
        }
    }
}

private fun formatTime(ms: Long): String {
    val s = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    return s.format(Date(ms))
}
