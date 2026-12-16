package com.example.memonow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.model.isInRecords
import com.example.memonow.ui.cards.CardView
import com.example.memonow.ui.viewmodel.HomeViewModel

/** 「记录」页：只放已完成的事（已登机 / 已上车 / 已取件…），与「事项」零重复 */
@Composable
fun RecordsScreen(onEdit: (Long) -> Unit = {}, viewModel: HomeViewModel = hiltViewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle(initialValue = emptyList())
    val done = cards.filter { it.isInRecords() }.sortedByDescending { it.doneAt ?: 0L }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 用页面底色 pageBg（=background），不要用 surface——深色下 surface 等于票面纸色 paper，
            // 会让票券和背景融成一片、看不出票券形状。与「今天」页保持一致。
            .background(MaterialTheme.colorScheme.background)
    ) {
        Text(
            "记录",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 24.dp)
        )
        Text(
            "已完成 ${done.size} 件 · 已登机、已上车、已取件…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 12.dp)
        )

        if (done.isEmpty()) {
            Text(
                "还没有已完成的事项\n完成一张卡片后会出现在这里",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier.padding(22.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { SectionLabel("已完成") }
                itemsIndexed(done, key = { _, c -> c.id }) { index, card ->
                    CardView(
                        card,
                        onTogglePin = viewModel::togglePin,
                        onComplete = viewModel::complete,
                        onSnooze = viewModel::snooze,
                        onUndo = viewModel::undo,
                        onEdit = { onEdit(card.id) },
                        onDelete = viewModel::deleteCard,
                        showDivider = index < done.lastIndex
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
        modifier = Modifier.padding(vertical = 6.dp)
    )
}
