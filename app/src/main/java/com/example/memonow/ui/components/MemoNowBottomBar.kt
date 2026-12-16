package com.example.memonow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memonow.theme.LocalTicketPalette

/** 悬浮胶囊 5 tab —— 今天 / 事项 / ＋ / 记录 / 我的（纸感配色） */
enum class MemoNowTab(val label: String, val glyph: String) {
    HOME("今天", "◎"),
    ITEMS("事项", "▦"),
    RECORDS("记录", "▤"),
    MINE("我的", "♙")
}

@Composable
fun MemoNowBottomBar(
    current: MemoNowTab,
    onTab: (MemoNowTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .width(320.dp)
            .height(72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(LocalTicketPalette.current.paper.copy(alpha = 0.97f))
            .border(1.dp, LocalTicketPalette.current.line, RoundedCornerShape(36.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        TabItem(MemoNowTab.HOME, current == MemoNowTab.HOME, accent) { onTab(MemoNowTab.HOME) }
        TabItem(MemoNowTab.ITEMS, current == MemoNowTab.ITEMS, accent) { onTab(MemoNowTab.ITEMS) }
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(accent)
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "新建卡片",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        TabItem(MemoNowTab.RECORDS, current == MemoNowTab.RECORDS, accent) { onTab(MemoNowTab.RECORDS) }
        TabItem(MemoNowTab.MINE, current == MemoNowTab.MINE, accent) { onTab(MemoNowTab.MINE) }
    }
}

@Composable
private fun TabItem(
    tab: MemoNowTab,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                tab.glyph,
                fontSize = 20.sp,
                color = if (selected) accent else LocalTicketPalette.current.soft
            )
        }
        Text(
            tab.label,
            fontSize = 13.sp,
            color = if (selected) LocalTicketPalette.current.ink else LocalTicketPalette.current.soft,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
