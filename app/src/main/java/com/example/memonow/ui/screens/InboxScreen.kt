package com.example.memonow.ui.screens

import android.content.Intent
import android.provider.Settings
import android.os.Build
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.memonow.intake.AutoCapturePrefs
import com.example.memonow.intake.CapturedItem
import com.example.memonow.intake.DraftState
import com.example.memonow.intake.NotificationListener
import com.example.memonow.ui.viewmodel.InboxViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * 收件箱：通知 / 短信通知 / 截屏自动捕获 → 本机自动识别成草稿 → 用户「确认入库」。
 * 草稿不会自动变成卡片；来源 App 白名单与自动识别开关可在这里调整。
 */
private fun isLikelyCustomRom(): Boolean {
    val m = (Build.MANUFACTURER.orEmpty() + " " + Build.BRAND.orEmpty())
    return listOf("xiaomi", "redmi", "huawei", "honor", "oppo", "vivo", "meizu", "oneplus", "realme")
        .any { m.contains(it, ignoreCase = true) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    onBack: () -> Unit,
    // 第二个参数为条目 id：保存成卡片成功后据此移除收件箱草稿
    onPickText: (String, String) -> Unit,
    onPickImage: (String, String) -> Unit,
    vm: InboxViewModel = hiltViewModel()
) {
    val items by vm.items.collectAsStateWithLifecycle(initialValue = emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 从系统设置页返回后 1 秒内自动刷新权限状态（原来 remember 无 key，永远不刷新）
    val listenerOn by produceState(NotificationListener.isEnabled(context), context) {
        while (true) {
            delay(1000)
            value = NotificationListener.isEnabled(context)
        }
    }
    // 服务真实连接状态：每秒刷新，覆盖「开关开着但服务假死」(覆盖安装后常见)。
    // 点「一键重连」或重开开关后，这里会在 1 秒内变成 true，自检卡随之消失。
    val serviceConnected by produceState(NotificationListener.connected, context) {
        while (true) {
            delay(1000)
            value = NotificationListener.connected
        }
    }

    var autoDraft by remember { mutableStateOf(AutoCapturePrefs.isAutoDraft(context)) }
    var captureOnly by remember { mutableStateOf(AutoCapturePrefs.captureOnlyAllowed(context)) }
    var allowedPkgs by remember { mutableStateOf(AutoCapturePrefs.allowed(context)) }

    // 候选来源取自「已知来源清单」：通知服务在后台登记，即使被入口过滤拦掉的 App 也在里面，
    // 否则开了只放行白名单后，新来源永远进不了收件箱、也就永远没机会被勾选。每秒刷新以同步后台写入。
    val knownSources by produceState(AutoCapturePrefs.knownSources(context), context) {
        while (true) {
            delay(1000)
            value = AutoCapturePrefs.knownSources(context)
        }
    }
    val sources = knownSources.toList().map { it.first to it.second }
        .sortedBy { it.second }
    val readyCount = items.count { it.state == DraftState.READY }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("收件箱（通知/截屏）") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (items.isNotEmpty()) IconButton(onClick = vm::clear) {
                        Icon(Icons.Filled.Delete, contentDescription = "清空")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                // 整页可滚动：空状态/少量条目时，底部说明文字不再被胶囊导航遮挡，也能下滑查看。
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!listenerOn) {
                // ① 系统开关没开：最基础的一档
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("未开启「通知读取」权限，无法自动捕获短信/通知。", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }) { Text("去开启") }
                    }
                }
            } else if (!serviceConnected) {
                // ② 开关开着、但服务没真正连上——覆盖安装 / 系统回收后偶发的「假死」。
                //    压缩成一行小提示条（不再是刺眼的大红块）：一行状态 + 两个文字按钮，
                //    功能不变。现在有断线自愈 + 组件重绑 + 15 分钟自检，这一档很少出现。
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "⚠️ 通知监听未连接",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            // 重连点击用「组件翻转 + rebind」组合拳（与 15 分钟心跳自检一致）：
                            // 纯 requestRebind 在部分国产 ROM 不生效，组件翻转强制系统重走注册流程，
                            // 效果约等于手动去设置关开一次。再 Toast 告知，1.5 秒后复查连接状态。
                            TextButton(onClick = {
                                NotificationListener.toggleComponent(context)
                                NotificationListener.rebind(context)
                                Toast.makeText(context, "已请求重连，请稍候…", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    delay(1500)
                                    if (!NotificationListener.connected) {
                                        Toast.makeText(
                                            context,
                                            "仍未连上：请点「去设置」把通知使用权关掉再打开一次",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        Toast.makeText(context, "重连成功，已恢复捕获", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }) { Text("重连", fontSize = 12.sp) }
                            TextButton(onClick = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }) { Text("去设置", fontSize = 12.sp) }
                        }
                        // 明确边界：这条提示只关乎通知捕获，别让用户误以为短信也漏了。
                        Text(
                            "只影响拼多多等「无短信的 App 通知」；快递短信照常抓取，不受影响。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (items.isEmpty()) {
                // ③ 开关开着、服务也连着，但还没捕获到内容——引导补国产系统额外设置
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "✅ 监听服务已连接。还没有捕获到内容——新短信/通知到达后会自动出现在这里。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            if (isLikelyCustomRom()) (
                                "小米 / 华为 / OPPO 等国产系统通常还要额外两步，否则短信广播与监听服务会被系统拦截或回收：\n"
                                    + "① 短信权限：设置 → 应用设置 → 权限管理 → 暂记 → 其他权限 →「通知类短信」设为始终允许；\n"
                                    + "② 后台存活：允许「自启动」、电池策略设为「无限制」。"
                            ) else {
                                "部分系统仍会拦截后台短信广播，或回收监听服务。"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            )
                        }) { Text("前往应用设置") }
                    }
                }
            }

            AutoDraftSettings(autoDraft, captureOnly, allowedPkgs, sources,
                onAutoDraft = { autoDraft = it; AutoCapturePrefs.setAutoDraft(context, it) },
                onCaptureOnly = {
                    captureOnly = it
                    AutoCapturePrefs.setCaptureOnlyAllowed(context, it)
                },
                onToggleSource = { pkg ->
                    AutoCapturePrefs.toggleAllowed(context, pkg)
                    allowedPkgs = AutoCapturePrefs.allowed(context)
                }
            )

            Text(
                "待确认草稿 $readyCount 张 · 共 ${items.size} 条捕获。只收通知栏与截屏捕获、不读历史短信库（无 READ_SMS）；新快递短信（含系统短信通知兜底）由严格规则直接入库，其它通知／截屏点「确认入库」才会写进卡片，识别全程在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )

            if (items.isEmpty()) {
                Text(
                    "暂无捕获。开启权限后，收到的短信/通知和截屏会自动出现在这里，并自动生成待确认草稿。",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                // 条目直接铺在外层可滚动 Column 里（捕获量通常很少），
                // 不再嵌套 LazyColumn+weight——后者在整页滚动容器里会失去滚动能力。
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items.forEach { item ->
                        ItemCard(
                            item = item,
                            onConfirm = vm::confirm,
                            onPickText = onPickText,
                            onPickImage = onPickImage,
                            onRemove = vm::remove
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoDraftSettings(
    autoDraft: Boolean,
    captureOnly: Boolean,
    allowedPkgs: Set<String>,
    sources: List<Pair<String, String>>,
    onAutoDraft: (Boolean) -> Unit,
    onCaptureOnly: (Boolean) -> Unit,
    onToggleSource: (String) -> Unit
) {
    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("自动识别", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("捕获后自动出草稿", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = autoDraft, onCheckedChange = onAutoDraft)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("只接收指定来源的通知", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = captureOnly, onCheckedChange = onCaptureOnly)
            }
            Text(
                "打开后，只有下面勾选的 App 通知会进收件箱，其它 App 的通知直接丢弃，" +
                    "不用再一条条点忽略。快递取件码走短信权限直接入库，不受此开关影响；" +
                    "截屏没有来源，始终会接收。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            if (captureOnly) {
                if (sources.isEmpty()) {
                    Text("还没有识别到任何 App 来源，收到一条通知后即可在这里勾选。", style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sources.forEach { (pkg, label) ->
                            val selected = pkg in allowedPkgs
                            TextButton(
                                onClick = { onToggleSource(pkg) },
                                colors = ButtonDefaults.textButtonColors(
                                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                            ) { Text(if (selected) "✓ $label" else label) }
                        }
                    }
                }
            }
            Text(
                "这里只显示通知栏里捕获到的文字：不读历史短信库（无 READ_SMS），" +
                    "「已隐藏敏感通知内容」等系统占位文字会自动忽略；" +
                    "新快递短信（含系统短信通知兜底）由严格规则直接入库，不会在这里重复出草稿。" +
                    "关闭自动识别后仍可手动点「识别为卡片」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun ItemCard(
    item: CapturedItem,
    onConfirm: (CapturedItem) -> Unit,
    onPickText: (String, String) -> Unit,
    onPickImage: (String, String) -> Unit,
    onRemove: (String) -> Unit
) {
    val label = com.example.memonow.model.Card.LABELS[com.example.memonow.model.Card.kindOf(item.kind)].orEmpty()
    val preview = item.text.takeIf { it.isNotBlank() }
        ?: item.ocrText.takeIf { it.isNotBlank() }
        ?: "[图片] ${item.imageUri?.substringAfterLast("/").orEmpty()}"

    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 4)

            when (item.state) {
                DraftState.READY -> {
                    Text(
                        "✓ 已自动识别为「$label」草稿",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        item.fields.entries.take(4).joinToString("　") { "${it.key}：${it.value}" },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2
                    )
                    Button(
                        onClick = { onConfirm(item) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("确认入库", fontWeight = FontWeight.SemiBold) }
                }
                DraftState.SKIPPED -> Text(
                    "未自动出草稿：${item.note}（可手动识别）",
                    style = MaterialTheme.typography.bodySmall
                )
                DraftState.NEW -> Text("等待自动识别，或已关闭自动识别", style = MaterialTheme.typography.bodySmall)
            }

            // 主操作整行强调色，次操作描边，忽略低调：与 HTML 预览同一套层级
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onPickText(URLEncoder.encode(item.text.ifBlank { item.ocrText }, "UTF-8"), item.id)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("识别为卡片", fontSize = 12.sp) }
                item.imageUri?.let { uri ->
                    OutlinedButton(
                        onClick = { onPickImage(URLEncoder.encode(uri, "UTF-8"), item.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("识别图片", fontSize = 12.sp) }
                }
                TextButton(
                    onClick = { onRemove(item.id) },
                    modifier = Modifier.weight(1f)
                ) { Text("忽略", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
            }
        }
    }
}
