package com.example.memonow.ui.cards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
/** 票券本体固定高度：用户选定的 140px 档，所有卡片等高、不随字段行数撑开 */
private val TICKET_HEIGHT = 140.dp
/** 状态胶囊：固定深墨底 + 浅米字，深浅模式与 18 套主题下都保持票券印刷质感（对齐 HTML 预览） */
private val BADGE_BG = Color(0xFF2A2620)
private val BADGE_INK = Color(0xFFEDE7DA)
/** 排版微调：统一的字间距 / 段间距（字距更松、行距更舒展），票券与操作区共用 */
private val TITLE_TRACKING = 1.sp
private val LABEL_TRACKING = 1.sp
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
 *  版式对齐图二（用户选定的票券设计）：放大存根、超大衬线大标题、深色胶囊状态徽标、
 *  舒展的衬线大字字段行；无顶部色条、无拼音、票券内不放任何操作按钮。
 *  本体固定 140.dp 高（用户选定的档位），字段区不撑高、超长值省略号收住，保证所有卡片等高。 */
@Composable
private fun TicketShell(
    card: Card,
    content: @Composable ColumnScope.() -> Unit
) {
    val pal = LocalTicketPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .padding(top = 10.dp, bottom = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(TICKET_HEIGHT)
                .clip(RoundedCornerShape(14.dp))
                .background(pal.paper)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TICKET_HEIGHT)
            ) {
                // 存根区：大号衬线类别名 / 票号 / 密集条码
                Column(
                    modifier = Modifier
                        .width(STUB_WIDTH)
                        .fillMaxHeight()
                        .background(pal.stub)
                        .padding(vertical = 12.dp, horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = Card.LABELS[card.kind].orEmpty(),
                        fontFamily = FontFamily.Serif,
                        fontSize = 19.sp,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.Bold,
                        color = pal.ink,
                        maxLines = 2,
                        textAlign = TextAlign.Center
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

                // 竖向撕票虚线
                Canvas(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                ) {
                    drawLine(
                        color = pal.tear,
                        start = Offset(0f, 0f),
                        end = Offset(0f, size.height),
                        strokeWidth = 1.6f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 9f), 0f)
                    )
                }

                // 主券区：标题固定顶部；字段区在剩余高度内垂直均匀铺满，不裁切、底部不留空
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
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
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = TITLE_TRACKING,
                            color = pal.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        StatusBadge(card)
                    }
                    // 字段区占满标题以下的剩余高度并垂直均匀铺开：
                    // 4 行不裁切、2 行地址自然下移、底部不留大片空白
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        content()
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
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = TITLE_TRACKING,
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
    if (value.isBlank()) return
    // 图二版式：左侧衬线小标签固定列宽，右侧衬线大字值；固定行高 + 省略号，保证票券等高
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            letterSpacing = LABEL_TRACKING,
            color = pal.soft,
            maxLines = 1,
            modifier = Modifier.width(60.dp)
        )
        Text(
            value,
            fontFamily = FontFamily.Serif,
            fontSize = 16.sp,
            letterSpacing = VALUE_TRACKING,
            color = pal.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TrainCard(card: Card) {
    TicketShell(card) {
        FieldRow("车次", card.fields["车次"].orEmpty())
        FieldRow("检票口", card.fields["检票口"].orEmpty())
        FieldRow("行程", "${card.fields["出发"].orEmpty()} → ${card.fields["到达"].orEmpty()}")
        FieldRow("车厢/座位", "${card.fields["车厢"].orEmpty()} 车 ${card.fields["座位"].orEmpty()} 座")
        card.startAt?.let { FieldRow("发车", formatTime(it)) }
    }
}

@Composable
private fun ExpressCard(card: Card) {
    TicketShell(card) {
        FieldRow("取件码", card.fields["取件码"].orEmpty())
        // 快递公司名已作为票券大标题（card.title）展示，不再重复列为字段行
        FieldRow("地址", card.fields["地址"].orEmpty())
        card.startAt?.let { FieldRow("有效期至", formatTime(it)) }
    }
}

@Composable
private fun ReminderCard(card: Card) {
    TicketShell(card) {
        FieldRow("时间", card.fields["时间"].orEmpty())
        FieldRow("备注", card.fields["备注"].orEmpty())
        card.startAt?.let { FieldRow("提醒于", formatTime(it)) }
    }
}

/** 通用票券：覆盖三种专属版式之外的类型，逐行列出该类型的字段。 */
@Composable
private fun GenericCard(card: Card) {
    TicketShell(card) {
        card.fields.forEach { (k, v) -> FieldRow(k, v) }
    }
}

private fun formatTime(ms: Long): String {
    val s = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
    return s.format(Date(ms))
}
