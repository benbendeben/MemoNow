package com.example.memonow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import com.example.memonow.model.dueLabel
import com.example.memonow.model.isInItems
import com.example.memonow.ui.cards.CardView
import com.example.memonow.ui.viewmodel.HomeViewModel

/**
 * 「事项」页：所有「未完成、且不在今天」的卡片。
 * 已延后属于未完成，就留在这里；已完成只在「记录」，三页互斥。
 * 到期日变成今天时，卡片自动离开本页、进入「今天」。
 */
@Composable
fun ItemsScreen(onEdit: (Long) -> Unit = {}, viewModel: HomeViewModel = hiltViewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle(initialValue = emptyList())
    var filter by remember { mutableStateOf<CardKind?>(null) }
    val active = cards.filter { it.isInItems() }
    val shown = if (filter == null) active else active.filter { it.kind == filter }
    val snoozed = shown.filter { it.status == CardStatus.SNOOZED }
    val rest = shown.filter { it.status != CardStatus.SNOOZED }
        .sortedBy { it.startAt ?: Long.MAX_VALUE }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 用页面底色 pageBg（=background），不要用 surface——深色下 surface 等于票面纸色 paper，
            // 会让票券和背景融成一片、看不出票券形状。与「今天」页保持一致。
            .background(MaterialTheme.colorScheme.background)
    ) {
        Text(
            "事项",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 24.dp)
        )
        Text(
            "未完成 ${active.size} 件 · 已完成的在「记录」里",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 12.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            item { TypeChip("全部", filter == null) { filter = null } }
            items(CardKind.entries.toList(), key = { it.name }) { kind ->
                TypeChip(Card.LABELS[kind].orEmpty(), filter == kind) { filter = kind }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val total = snoozed.size + rest.size
            var cursor = 0
            if (snoozed.isNotEmpty()) {
                val base = cursor
                item { GroupLabel("已延后 · 仍是未完成") }
                itemsIndexed(snoozed, key = { _, c -> c.id }) { i, card ->
                    ItemCard(viewModel, card, onEdit, showDivider = base + i < total - 1)
                }
                cursor += snoozed.size
            }
            if (rest.isNotEmpty()) {
                val base = cursor
                item { GroupLabel(if (filter == null) "未到今天 / 已过期 · 到期自动进今天" else Card.LABELS[filter].orEmpty()) }
                itemsIndexed(rest, key = { _, c -> c.id }) { i, card ->
                    ItemCard(viewModel, card, onEdit, showDivider = base + i < total - 1)
                }
            }
            if (snoozed.isEmpty() && rest.isEmpty()) {
                item {
                    Text(
                        "这一类暂时没有未完成的事项\n今天到期的都在「今天」，已完成的在「记录」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemCard(viewModel: HomeViewModel, card: Card, onEdit: (Long) -> Unit, showDivider: Boolean) {
    Text(
        card.dueLabel(),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
    )
    // 「修改 / 删除」与另外两页一样由 CardView 统一提供，
    // 「立即恢复」也已在 SNOOZED 状态的主操作行里，这里不再重复挂一行文字链接。
    CardView(
        card,
        onTogglePin = viewModel::togglePin,
        onComplete = viewModel::complete,
        onSnooze = viewModel::snooze,
        onUndo = viewModel::undo,
        onEdit = { onEdit(card.id) },
        onDelete = viewModel::deleteCard,
        showDivider = showDivider
    )
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        modifier = Modifier.padding(vertical = 6.dp)
    )
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
    }
}
