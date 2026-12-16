package com.example.memonow.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.memonow.data.ThemePrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val themePrefs: ThemePrefs
) : ViewModel() {
    val themeId: Flow<String> = themePrefs.themeId

    fun setTheme(id: String) {
        viewModelScope.launch { themePrefs.setTheme(id) }
    }

    // 外观模式：0 = 跟随系统，1 = 浅色，2 = 深色
    val uiMode: Flow<Int> = themePrefs.uiMode

    fun setUiMode(mode: Int) {
        viewModelScope.launch { themePrefs.setUiMode(mode) }
    }
}
