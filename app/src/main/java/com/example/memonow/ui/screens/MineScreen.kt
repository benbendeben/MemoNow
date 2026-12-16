package com.example.memonow.ui.screens

import com.example.memonow.BuildConfig
import com.example.memonow.R
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.theme.DEFAULT_THEME_ID
import com.example.memonow.theme.THEME_CATALOG
import com.example.memonow.theme.LocalTicketPalette
import com.example.memonow.ui.components.PermissionRationale
import com.example.memonow.ui.components.PermissionRationaleDialog
import com.example.memonow.ui.viewmodel.SettingsViewModel
import com.example.memonow.intake.NotificationListener

/**
 * 「我的」页：主题、收件箱、通知读取权限、关于与卡片类型都收在这里。
 */
@Composable
fun MineScreen(
    onTheme: () -> Unit,
    onInbox: () -> Unit,
    onAbout: () -> Unit = {},
    onCardTypes: () -> Unit = {},
    onPrivacy: () -> Unit = {},
    onSponsor: () -> Unit = {},
    settings: SettingsViewModel = hiltViewModel()
) {
    val themeId by settings.themeId.collectAsStateWithLifecycle(initialValue = DEFAULT_THEME_ID)
    val themeName = THEME_CATALOG.firstOrNull { it.id == themeId }?.name ?: THEME_CATALOG.first().name
    val context = LocalContext.current
    // 点「通知读取权限」先弹场景化告知，用户点确认后才跳系统设置页（合规要求）
    var showNotificationRationale by remember { mutableStateOf(false) }
    // 「通知读取权限」状态轮询：用户从系统设置页返回时自动刷新，避免在「我的」页看不到是否生效
    val listenerOn by produceState(NotificationListener.isEnabled(context), context) {
        while (true) {
            delay(1000)
            value = NotificationListener.isEnabled(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 96.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .border(1.dp, LocalTicketPalette.current.line, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("◉", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "我的暂记",
                    style = MaterialTheme.typography.titleLarge,
                    color = LocalTicketPalette.current.ink
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "数据仅存本机 · 不发布",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalTicketPalette.current.soft
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Group("外观") {
            MineRow("🎨", "主题", "18 套纸感配色，随选随换", themeName, onTheme)
        }
        Group("识别与权限") {
            MineRow("📥", "收件箱", "通知 / 短信 / 截屏自动捕获并出草稿，确认后才入库", "", onInbox)
            MineRow(
                "🔔", "通知读取权限", "用于自动捕获短信与 App 通知",
                if (listenerOn) "已开启" else "去开启"
            ) { showNotificationRationale = true }
            MineRow(
                "🔋", "电池无限制", "让小组件常驻、到点上屏、跨天归集更稳定", "去设置"
            ) {
                openBatterySettings(context)
            }
        }
        Group("关于") {
            MineRow("📖", "关于 暂记", "它做什么用 · 有哪些功能 · 锁屏显示说明", BuildConfig.VERSION_NAME, onAbout)
            MineRow("🎫", "卡片类型", "取拿 / 出行 / 票务 / 约会 / 钱物 · 共 16 类", "16 类", onCardTypes)
            MineRow("📜", "隐私政策", "首次启动已单独征求同意 · 随时查看全文", "查看", onPrivacy)
            MineRow("☕", "请我喝杯咖啡", "随缘打赏 · 所有功能免费开放", "查看", onSponsor)
        }

        // 场景化告知：说明权限名称、具体功能、用途与处理方式，且不会自动消失；
        // 必须用户主动点「同意并前往设置」才跳系统「通知使用权」页。
        if (showNotificationRationale) {
            PermissionRationaleDialog(
                title = PermissionRationale.NOTIFICATION_TITLE,
                permissionName = PermissionRationale.NOTIFICATION_NAME,
                purpose = PermissionRationale.NOTIFICATION_PURPOSE,
                scope = PermissionRationale.NOTIFICATION_SCOPE,
                confirmLabel = "同意并前往设置",
                onConfirm = {
                    showNotificationRationale = false
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
                onDismiss = { showNotificationRationale = false }
            )
        }
    }
}

@Composable
private fun Group(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LocalTicketPalette.current.paper)
            .border(1.dp, LocalTicketPalette.current.line, RoundedCornerShape(16.dp))
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = LocalTicketPalette.current.soft,
            modifier = Modifier.padding(start = 14.dp, top = 11.dp, bottom = 4.dp)
        )
        content()
    }
}

@Composable
private fun MineRow(
    icon: String,
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(LocalTicketPalette.current.stub),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, fontSize = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = LocalTicketPalette.current.ink
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalTicketPalette.current.soft,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        if (value.isNotEmpty()) {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = LocalTicketPalette.current.soft
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            "›",
            fontSize = 18.sp,
            color = LocalTicketPalette.current.soft
        )
    }
}

/**
 * 打开「电池无限制 / 省电策略」设置页（2026-11-15 用户实测修复）。
 *
 * 旧版根因：先跳 Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS，
 * 但小米 / HyperOS 会把这个标准 action 接到「应用的电池使用情况」页 —— 那个页面
 * 只有「允许后台使用」开关，并不能选「无限制」。而且 startActivity 不抛异常，
 * 于是 runCatching 的 .onFailure 降级永远不触发，用户就被困在这个错页里。
 *
 * 修法（参考 GitHub 上国产 ROM 保活实践）：
 *  - 小米系优先跳厂商「省电策略」页 com.miui.powerkeeper/.ui.HiddenAppsConfigActivity，
 *    带 package_name / package_label，页面里能直接选「无限制」；
 *  - 显式 ComponentName 要么跳对、要么抛 ActivityNotFoundException，不会「跳错还不报错」；
 *  - 非小米机型走标准电池优化列表；两者都失败回退到应用详情页；
 *  - 全部尝试后给 Toast 明确引导。系统不允许 App 替用户把省电策略设成「无限制」，
 *    最后一步必须手动点，这一点如实告诉用户，不再假装「点一下就设好了」。
 *  - 不申请 REQUEST_IGNORE_BATTERY_OPTIMIZATIONS（沿用原设计：审核限制 + 多一项权限）。
 */
private fun openBatterySettings(context: Context) {
    val pkg = context.packageName
    val label = context.getString(R.string.app_name)
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    val miui = Build.MANUFACTURER.equals("Xiaomi", true) ||
        Build.BRAND.equals("Xiaomi", true) ||
        Build.BRAND.equals("Redmi", true) ||
        Build.BRAND.equals("POCO", true)

    val candidates = mutableListOf<Intent>()
    if (miui) {
        candidates += Intent().setComponent(
            ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
        ).putExtra("package_name", pkg).putExtra("package_label", label)
    } else {
        candidates += Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }
    // 通用兜底：应用详情页，从「省电策略 / 电池」进入
    candidates += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:$pkg"))

    var opened = false
    for (i in candidates) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isSuccess) { opened = true; break }
    }

    val msg = when {
        !opened -> "未找到系统电池设置，请手动：设置 → 应用 → $label → 省电策略 → 无限制"
        pm?.isIgnoringBatteryOptimizations(pkg) == true ->
            "已在电池优化白名单；若页面里有「省电策略」，请再选为「无限制」（国产系统会多管一层）"
        else -> "请在打开的页面把「省电策略 / 电池优化」设为「无限制」；最后一步需你手动确认，App 无法代设"
    }
    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
}
