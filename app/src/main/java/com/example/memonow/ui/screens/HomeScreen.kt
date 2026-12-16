package com.example.memonow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.model.SolarCalendar
import com.example.memonow.model.isToday
import com.example.memonow.theme.LocalTicketPalette
import com.example.memonow.ui.cards.CardView
import com.example.memonow.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.delay

/**
 * 「今天」页 —— 暖白纸感头图 + 衬线标题 + 票券卡片清单。
 * 卡片由日期自动归集：到期日在今天、或长期有效的未完成卡片自动出现在这里；
 * 未来的卡片留在「事项」，到了当天自动移进来（无需手动搬动）。
 */
@Composable
fun HomeScreen(
    onItems: () -> Unit = {},
    onEdit: (Long) -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val cards by viewModel.cards.collectAsStateWithLifecycle(initialValue = emptyList())

    // 每分钟刷新一次「今天」基准，跨过零点时列表与头图日历自动重算
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = System.currentTimeMillis()
        }
    }

    val today = cards.filter { it.isToday(now) }
    val pal = LocalTicketPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        PaperHeader(now, today.size)

        if (today.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (cards.isEmpty()) {
                    // 全新安装：数据库里一张卡片都没有。首次启动不再写入示例卡片，
                    // 所以这里不能说「都处理完了」——用户还没开始用。
                    Text(
                        "还没有任何卡片 ✦",
                        color = pal.soft,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点底部中间的 ＋ 新建第一张，\n或把短信 / 通知 / 截图分享进来自动识别",
                        color = pal.soft,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        "今天的事都处理完了 ✦",
                        color = pal.soft,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onItems) { Text("去「事项」里看看之后的事") }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(today, key = { _, c -> c.id }) { index, card ->
                    CardView(
                        card,
                        onTogglePin = viewModel::togglePin,
                        onComplete = viewModel::complete,
                        onSnooze = viewModel::snooze,
                        onUndo = viewModel::undo,
                        onEdit = { onEdit(card.id) },
                        onDelete = viewModel::deleteCard,
                        showDivider = index < today.lastIndex
                    )
                }
            }
        }
    }
}

/**
 * 纸感头图：暖白纸底、衬线大标题「今天」、真实日历小字与节气 / 节日印章。
 * 深色渐变底已移除，日期 / 星期字样放大，便于一眼看清；底部一条细线分隔清单。
 */
@Composable
private fun PaperHeader(now: Long, count: Int) {
    val pal = LocalTicketPalette.current
    val info = SolarCalendar.of(now)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(pal.pageBg)
            .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            info.seal?.let { seal ->
                Box(
                    modifier = Modifier
                        .size(width = 26.dp, height = 34.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFFB1442F)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        seal.take(2).toCharArray().joinToString("\n"),
                        color = Color.White,
                        fontSize = 12.sp,
                        lineHeight = 13.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Column {
                Text(
                    info.title,
                    fontFamily = FontFamily.Serif,
                    color = pal.soft,
                    fontSize = 13.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Normal
                )
                info.sub?.let {
                    Spacer(Modifier.height(3.dp))
                    Text(it, fontFamily = FontFamily.Serif, color = pal.soft, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "今天",
            fontFamily = FontFamily.Serif,
            fontSize = 40.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 10.sp,
            color = pal.ink
        )
        // 落款细线：标题下的一枚短墨线，纸感书册味（对齐 HTML 预览 .today::after）
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(2.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (count == 0) "今天还没有安排，慢慢来" else "今天还有 $count 件小事，慢慢来",
            fontFamily = FontFamily.Serif,
            fontSize = 13.sp,
            letterSpacing = 1.sp,
            color = pal.soft
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(pal.line)
        )
    }
}
