package com.example.memonow.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** 默认主题：suzhi（名称以 THEME_CATALOG 为准） */
const val DEFAULT_THEME_ID = "suzhi"

/**
 * 一套主题：稳定 id + 双字物名 + 强调色 + 色板展示色。
 * 18 套命名与配色均为本 App 独立设计，采用「双字物名」体系，与外部任何产品无关。
 */
data class ThemeEntry(
    val id: String,
    val name: String,
    val accent: Color,   // 强调色：类别色条 / 票券存根 / 标题 / 导航高亮 / 按钮
    val swatch: Color    // 主题选择页的大色块
)

/**
 * 18 色微调记录（B12）：仅微调 8 个近色，CIELAB ΔE76 最小对由 16.89 提升到 21.22：
 * 青莲 #801DAE→#8421B2、靛青 #177CB0→#1386BF、黎色 #75664D→#736251、
 * 棕黑 #7C4B00→#704200、紫色 #8D4BBB→#9751BC、棕红 #9B4400→#A44900、
 * 靛蓝 #065279→#035078、秋色 #896C39→#937241。
 * 双字物名与 id 全部不变；深浅色票面/墨色对比度仍 ≥ 8.97，onPrimary ≥ 4.05。
 */
val THEME_CATALOG: List<ThemeEntry> = listOf(
    ThemeEntry("suzhi", "墨色", Color(0xFF50616D), Color(0xFF50616D)),
    ThemeEntry("yama", "青莲", Color(0xFF8421B2), Color(0xFF8421B2)),
    ThemeEntry("maisui", "绯红", Color(0xFFC83C23), Color(0xFFC83C23)),
    ThemeEntry("shizi", "绿沉", Color(0xFF0C8918), Color(0xFF0C8918)),
    ThemeEntry("zhuying", "棕绿", Color(0xFF827100), Color(0xFF827100)),
    ThemeEntry("ouhe", "绛紫", Color(0xFF8C4356), Color(0xFF8C4356)),
    ThemeEntry("dingxiang", "宝蓝", Color(0xFF4B5CC4), Color(0xFF4B5CC4)),
    ThemeEntry("qingkong", "松绿", Color(0xFF057748), Color(0xFF057748)),
    ThemeEntry("xinhuang", "樱红", Color(0xFFC93756), Color(0xFFC93756)),
    ThemeEntry("dianlan", "靛青", Color(0xFF1386BF), Color(0xFF1386BF)),
    ThemeEntry("hushi", "茶色", Color(0xFFB35C44), Color(0xFFB35C44)),
    ThemeEntry("taihen", "黎色", Color(0xFF736251), Color(0xFF736251)),
    ThemeEntry("qiuxiang", "棕黑", Color(0xFF704200), Color(0xFF704200)),
    ThemeEntry("yanhui", "黛紫", Color(0xFF574266), Color(0xFF574266)),
    ThemeEntry("songyan", "紫色", Color(0xFF9751BC), Color(0xFF9751BC)),
    ThemeEntry("yantai", "棕红", Color(0xFFA44900), Color(0xFFA44900)),
    ThemeEntry("xuanye", "靛蓝", Color(0xFF035078), Color(0xFF035078)),
    ThemeEntry("yuebai", "秋色", Color(0xFF937241), Color(0xFF937241))
)

private fun entryFor(themeId: String): ThemeEntry =
    THEME_CATALOG.firstOrNull { it.id == themeId } ?: THEME_CATALOG.first()

/** 卡片强调色（类别色条 / 存根 / 标题 / 撕票线强调） */
fun accentFor(themeId: String): Color = entryFor(themeId).accent

/** 主题色板展示色 */
fun swatchFor(themeId: String): Color = entryFor(themeId).swatch

/**
 * 票券卡片的纸感色板，随所选主题与深浅模式一起变化：
 *  - 浅色：页面底 / 票面 / 存根都是「强调色向白微染」的纸色，墨色深，保证可读；
 *  - 深色：页面底压得更暗、票面提亮成暗纸（票面明显亮于背景），存根居中，墨色浅，票券形制清晰可辨。
 * 切换主题时纸色明显跟着变，主题选择不再是「只换一个小色条」。
 */
data class TicketPalette(
    val pageBg: Color,
    val paper: Color,
    val stub: Color,
    val ink: Color,
    val soft: Color,
    val line: Color,
    val tear: Color,
    val divider: Color   // 卡片区域分隔虚线：随主题/深浅派生，保证两种模式都清晰可见
)

fun ticketPalette(themeId: String, dark: Boolean): TicketPalette {
    val a = entryFor(themeId).accent
    return if (dark) TicketPalette(
        // 票面提亮、背景压暗、存根居中：三者拉开梯度，票券从背景中清晰浮出。
        // 票面从「混黑 74%」提到「混黑 52%」，背景从 82% 压到 90%，存根落在 72%。
        pageBg = lerp(a, Color.Black, 0.90f),
        paper  = lerp(a, Color.Black, 0.52f),
        stub   = lerp(a, Color.Black, 0.72f),
        ink    = Color(0xFFEDE7DA),
        soft   = lerp(a, Color.White, 0.62f),
        line    = lerp(a, Color.White, 0.26f),
        tear    = lerp(a, Color.White, 0.30f),
        divider = lerp(a, Color.White, 0.32f)   // 深色下提亮，虚线清晰
    ) else TicketPalette(
        pageBg = lerp(a, Color.White, 0.88f),
        paper  = lerp(a, Color.White, 0.94f),
        stub   = lerp(a, Color.White, 0.82f),
        ink    = Color(0xFF2B2A26),
        soft   = lerp(a, Color(0xFF6B6356), 0.50f),
        line    = lerp(a, Color.White, 0.80f),
        tear    = lerp(a, Color.White, 0.74f),
        divider = lerp(a, Color.White, 0.55f)   // 浅色下加深，虚线可见
    )
}

/** 当前界面的票券色板；由 MemoNowTheme 注入，所有界面统一从这里取色，确保随主题/深浅变化 */
val LocalTicketPalette = staticCompositionLocalOf { ticketPalette(DEFAULT_THEME_ID, false) }

/**
 * 浅色 / 深色两套方案：页面底、票面、墨色全部跟随主题强调色派生，
 * 只有 primary 系列与强调色一致；深色模式单独成一套，保证暗纸可读。
 */
private fun schemeFor(themeId: String, dark: Boolean): ColorScheme {
    val a = entryFor(themeId).accent
    val p = ticketPalette(themeId, dark)
    val onA = if (a.luminance() > 0.5f) p.ink else Color.White
    return if (dark) darkColorScheme(
        primary = a,
        onPrimary = onA,
        secondary = a,
        onSecondary = onA,
        tertiary = a,
        background = p.pageBg,
        onBackground = p.ink,
        surface = p.paper,
        onSurface = p.ink,
        surfaceVariant = p.stub,
        onSurfaceVariant = p.ink,
        surfaceTint = a,
        outline = p.line,
        outlineVariant = p.line,
        primaryContainer = a.copy(alpha = 0.30f),
        onPrimaryContainer = p.ink,
        secondaryContainer = p.stub,
        onSecondaryContainer = p.ink
    ) else lightColorScheme(
        primary = a,
        onPrimary = onA,
        secondary = a,
        onSecondary = onA,
        tertiary = a,
        background = p.pageBg,
        onBackground = p.ink,
        surface = p.paper,
        onSurface = p.ink,
        surfaceVariant = p.stub,
        onSurfaceVariant = p.ink,
        surfaceTint = a,
        outline = p.line,
        outlineVariant = p.line,
        primaryContainer = a.copy(alpha = 0.14f),
        onPrimaryContainer = p.ink,
        secondaryContainer = p.stub,
        onSecondaryContainer = p.ink
    )
}

/**
 * 应用主题入口。
 * @param themeId 18 套纸感主题之一
 * @param darkMode 是否进入深色模式（由「外观」偏好 + 系统设置共同决定）
 */
@Composable
fun MemoNowTheme(
    themeId: String = DEFAULT_THEME_ID,
    darkMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = ticketPalette(themeId, darkMode)
    CompositionLocalProvider(LocalTicketPalette provides palette) {
        MaterialTheme(
            colorScheme = schemeFor(themeId, darkMode),
            content = content
        )
    }
}
