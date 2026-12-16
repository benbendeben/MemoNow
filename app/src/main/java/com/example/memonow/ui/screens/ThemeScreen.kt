package com.example.memonow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.theme.DEFAULT_THEME_ID
import com.example.memonow.theme.LocalTicketPalette
import com.example.memonow.theme.THEME_CATALOG
import com.example.memonow.theme.accentFor
import com.example.memonow.ui.viewmodel.SettingsViewModel

private fun textOn(c: Color): Color = if (c.luminance() > 0.6f) Color(0xFF2B2A26) else Color.White

private val MODE_ITEMS = listOf(
    Triple(0, "🌗", "跟随系统"),
    Triple(1, "☀️", "浅色"),
    Triple(2, "🌙", "深色")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val current by viewModel.themeId.collectAsStateWithLifecycle(initialValue = DEFAULT_THEME_ID)
    val uiMode by viewModel.uiMode.collectAsStateWithLifecycle(initialValue = 0)
    val pal = LocalTicketPalette.current

    Scaffold(
        containerColor = pal.pageBg,
        topBar = {
            TopAppBar(
                title = { Text("主题与外观") },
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
                .padding(12.dp)
        ) {
            Text("外观", style = MaterialTheme.typography.labelLarge, color = pal.ink)
            SpacerFix()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MODE_ITEMS.forEach { (mode, glyph, label) ->
                    ModeChip(
                        modifier = Modifier.weight(1f),
                        mode = mode,
                        glyph = glyph,
                        label = label,
                        selected = mode == uiMode,
                        current = current,
                        onClick = { viewModel.setUiMode(mode) }
                    )
                }
            }

            SpacerFix(height = 18.dp)
            Text("纸感配色（18 套）", style = MaterialTheme.typography.labelLarge, color = pal.ink)
            SpacerFix()

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(THEME_CATALOG, key = { it.id }) { entry ->
                    val selected = entry.id == current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pal.paper)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) entry.accent else pal.line,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { viewModel.setTheme(entry.id) }
                            .padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(entry.swatch),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = entry.name, color = textOn(entry.swatch))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .padding(top = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (selected) "✓ 已选" else entry.name,
                                color = if (selected) entry.accent else pal.soft,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    modifier: Modifier = Modifier,
    mode: Int,
    glyph: String,
    label: String,
    selected: Boolean,
    current: String,
    onClick: () -> Unit
) {
    val pal = LocalTicketPalette.current
    val accent = accentFor(current)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(pal.paper)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else pal.line,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(glyph, style = MaterialTheme.typography.titleLarge, color = if (selected) accent else pal.ink)
        Text(
            label,
            color = if (selected) accent else pal.ink,
            style = MaterialTheme.typography.labelMedium
        )
        Text(
            if (selected) "✓ 已选" else "点击切换",
            color = pal.soft,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun SpacerFix(height: androidx.compose.ui.unit.Dp = 8.dp) {
    androidx.compose.foundation.layout.Spacer(Modifier.height(height))
}
