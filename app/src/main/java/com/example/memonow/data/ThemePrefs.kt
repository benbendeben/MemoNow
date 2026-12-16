package com.example.memonow.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.memonow.theme.DEFAULT_THEME_ID
import com.example.memonow.theme.THEME_CATALOG
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "memonow_prefs")

/** 用户所选主题 id 的持久化（DataStore，依赖已在 P2 加入） */
@Singleton
class ThemePrefs @Inject constructor(@ApplicationContext context: Context) {
    private val ds = context.dataStore
    private val KEY = stringPreferencesKey("theme_id")

    // 旧版本可能存着已下线的主题 id；命中目录才使用，否则回落到默认主题。
    val themeId: Flow<String> = ds.data.map { prefs ->
        val saved = prefs[KEY]
        if (saved != null && THEME_CATALOG.any { it.id == saved }) saved else DEFAULT_THEME_ID
    }

    suspend fun setTheme(id: String) {
        ds.edit { it[KEY] = id }
    }

    // 外观模式：0 = 跟随系统，1 = 浅色，2 = 深色。默认跟随系统。
    private val MODE_KEY = intPreferencesKey("ui_mode")
    val uiMode: Flow<Int> = ds.data.map { it[MODE_KEY] ?: 0 }

    suspend fun setUiMode(mode: Int) {
        ds.edit { it[MODE_KEY] = mode }
    }
}
