package com.example.memonow.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.memonow.data.PrivacyPrefs
import com.example.memonow.intake.NotificationInbox
import com.example.memonow.theme.DEFAULT_THEME_ID
import com.example.memonow.theme.MemoNowTheme
import com.example.memonow.ui.components.MemoNowBottomBar
import com.example.memonow.ui.components.MemoNowTab
import com.example.memonow.ui.components.PermissionRationale
import com.example.memonow.ui.components.PermissionRationaleDialog
import com.example.memonow.ui.components.PrivacyConsentDialog
import com.example.memonow.ui.screens.AboutScreen
import com.example.memonow.ui.screens.AddCardScreen
import com.example.memonow.ui.screens.HomeScreen
import com.example.memonow.ui.screens.InboxScreen
import com.example.memonow.ui.screens.ItemsScreen
import com.example.memonow.ui.screens.MineScreen
import com.example.memonow.ui.screens.PrivacyPolicyDialog
import com.example.memonow.ui.screens.PrivacyPolicyScreen
import com.example.memonow.ui.screens.RecordsScreen
import com.example.memonow.ui.screens.SponsorScreen
import com.example.memonow.ui.screens.ThemeScreen
import com.example.memonow.ui.viewmodel.SettingsViewModel
import java.net.URLEncoder

/**
 * App 根组合。
 *
 * 【合规 · 勿回退】首次启动《隐私政策》同意门禁放在这里，而不是 MainActivity：
 *  - 未同意时只渲染独立同意弹窗，主界面（NavHost / 各 ViewModel / 数据库读取）完全不组合，
 *    因此同意之前不会申请任何运行时权限、不会读取任何短信 / 通知内容、不会初始化设备端能力；
 *    SmsReceiver 与 NotificationListener 另有入口守卫做双保险（静态广播随时可能投递）。
 *  - 同意之后才弹「权限场景化告知」，用户再点一次「同意并开启」才调用
 *    onRequestRuntimePermissions 触发系统权限弹窗；这一步由 Activity 回调执行。
 *  - 弹窗必须二选一：不同意走 onExitApp 直接结束，不存在默认同意或被静默跳过。
 */
@Composable
fun MemoNowApp(
    sharedText: String? = null,
    sharedImage: String? = null,
    onExitApp: () -> Unit = {},
    onRequestRuntimePermissions: () -> Unit = {}
) {
    // 读取用户持久选择的主题与外观模式。
    val settings: SettingsViewModel = hiltViewModel()
    val themeId by settings.themeId.collectAsStateWithLifecycle(initialValue = DEFAULT_THEME_ID)
    val uiMode by settings.uiMode.collectAsStateWithLifecycle(initialValue = 0)
    val systemDark = isSystemInDarkTheme()
    // 0 跟随系统，1 浅色，2 深色
    val darkMode = when (uiMode) {
        1 -> false
        2 -> true
        else -> systemDark
    }

    MemoNowTheme(themeId = themeId, darkMode = darkMode) {
        val context = LocalContext.current
        var consented by remember { mutableStateOf(PrivacyPrefs.hasAgreed(context)) }
        var showPolicyDialog by remember { mutableStateOf(false) }
        var showSmsRationale by remember { mutableStateOf(false) }

        if (!consented) {
            // 门禁：不渲染主界面，避免同意前读取任何本机内容
            PrivacyConsentDialog(
                onAgree = {
                    PrivacyPrefs.setAgreed(context)
                    consented = true
                    showSmsRationale = true
                },
                onDisagree = onExitApp,
                onViewPolicy = { showPolicyDialog = true }
            )
            if (showPolicyDialog) {
                PrivacyPolicyDialog(onDismiss = { showPolicyDialog = false })
            }
        } else {
            val nav = rememberNavController()
            var tab by remember { mutableStateOf(MemoNowTab.HOME) }
            val enc: (String?) -> String = { s -> s?.let { URLEncoder.encode(it, "UTF-8") }.orEmpty() }

            fun navigateTo(route: String, target: MemoNowTab) {
                tab = target
                nav.navigate(route) { launchSingleTop = true }
            }

            fun openPolicy() {
                nav.navigate("privacy") { launchSingleTop = true }
            }

            // 若由系统分享唤起，直接进入新建页并带入内容。
            // key 用分享内容本身：App 已在前台时 onNewIntent 刷新内容也能再次进新建页。
            // 注意：这段只在「已同意」分支里，未同意时不处理分享内容（合规）。
            LaunchedEffect(sharedText, sharedImage) {
                if (!sharedText.isNullOrBlank() || !sharedImage.isNullOrBlank()) {
                    nav.navigate("add?text=${enc(sharedText)}&image=${enc(sharedImage)}") {
                        launchSingleTop = true
                    }
                }
            }

            Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    NavHost(
                        navController = nav,
                        startDestination = "home",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 96.dp) // 给放大后的悬浮胶囊导航留出空间
                    ) {
                        composable("home") {
                            HomeScreen(
                                onItems = { navigateTo("items", MemoNowTab.ITEMS) },
                                onEdit = { id -> nav.navigate("edit/$id") { launchSingleTop = true } }
                            )
                        }
                        composable("items") {
                            ItemsScreen(onEdit = { id -> nav.navigate("edit/$id") { launchSingleTop = true } })
                        }
                        composable("records") {
                            RecordsScreen(onEdit = { id -> nav.navigate("edit/$id") { launchSingleTop = true } })
                        }
                        composable("mine") {
                            MineScreen(
                                onTheme = { navigateTo("theme", MemoNowTab.MINE) },
                                onInbox = { navigateTo("inbox", MemoNowTab.MINE) },
                                onAbout = { nav.navigate("about") { launchSingleTop = true } },
                                onCardTypes = { nav.navigate("about_types") { launchSingleTop = true } },
                                onPrivacy = ::openPolicy,
                                onSponsor = { nav.navigate("sponsor") { launchSingleTop = true } }
                            )
                        }
                        composable(
                            route = "add?text={text}&image={image}&sourceId={sourceId}",
                            arguments = listOf(
                                navArgument("text") { nullable = true; defaultValue = null; type = NavType.StringType },
                                navArgument("image") { nullable = true; defaultValue = null; type = NavType.StringType },
                                // 收件箱「识别为卡片」带来的草稿条目 id，保存成功后据此移除该草稿
                                navArgument("sourceId") { nullable = true; defaultValue = null; type = NavType.StringType }
                            )
                        ) { backStack ->
                            AddCardScreen(
                                onBack = { nav.popBackStack() },
                                initialText = backStack.arguments?.getString("text"),
                                initialImage = backStack.arguments?.getString("image"),
                                sourceInboxId = backStack.arguments?.getString("sourceId"),
                                // 真正保存成卡片后才移除收件箱草稿；传 null（普通新建）时不移除
                                onSaved = { id -> if (id != null) NotificationInbox.remove(id) }
                            )
                        }
                        // 修改已有卡片：复用新建表单，按 id 回显，保存走 repository.update
                        composable(
                            route = "edit/{cardId}",
                            arguments = listOf(navArgument("cardId") { type = NavType.LongType })
                        ) { backStack ->
                            AddCardScreen(
                                onBack = { nav.popBackStack() },
                                editId = backStack.arguments?.getLong("cardId") ?: 0L
                            )
                        }
                        composable("about") {
                            AboutScreen(
                                onBack = { nav.popBackStack() },
                                focusTypes = false,
                                onOpenPolicy = ::openPolicy
                            )
                        }
                        composable("about_types") {
                            AboutScreen(
                                onBack = { nav.popBackStack() },
                                focusTypes = true,
                                onOpenPolicy = ::openPolicy
                            )
                        }
                        // 独立成文的《隐私政策》全文页：首次弹窗、关于页、我的页都可进入
                        composable("privacy") {
                            PrivacyPolicyScreen(onBack = { nav.popBackStack() })
                        }
                        // 纯打赏页：本地静态收款码图片，不联网、不解锁任何功能
                        composable("sponsor") {
                            SponsorScreen(onBack = { nav.popBackStack() })
                        }
                        composable("theme") { ThemeScreen(onBack = { nav.popBackStack() }) }
                        composable("inbox") {
                            InboxScreen(
                                onBack = { nav.popBackStack() },
                                onPickText = { text, id -> nav.navigate("add?text=$text&sourceId=$id") },
                                onPickImage = { uri, id -> nav.navigate("add?image=$uri&sourceId=$id") }
                            )
                        }
                    }

                    MemoNowBottomBar(
                        current = tab,
                        onTab = { t ->
                            when (t) {
                                MemoNowTab.HOME -> navigateTo("home", MemoNowTab.HOME)
                                MemoNowTab.ITEMS -> navigateTo("items", MemoNowTab.ITEMS)
                                MemoNowTab.RECORDS -> navigateTo("records", MemoNowTab.RECORDS)
                                MemoNowTab.MINE -> navigateTo("mine", MemoNowTab.MINE)
                            }
                        },
                        onAdd = { navigateTo("add", tab) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp)
                    )
                }
            }
        }

        // 权限场景化告知：同意政策之后、系统权限弹窗之前。
        // 说明不会自动消失，必须用户主动点「同意并开启」或「暂不」（AppGallery 审核口径）。
        if (showSmsRationale) {
            PermissionRationaleDialog(
                title = PermissionRationale.RUNTIME_TITLE,
                permissionName = PermissionRationale.RUNTIME_NAME,
                purpose = PermissionRationale.RUNTIME_PURPOSE,
                scope = PermissionRationale.RUNTIME_SCOPE,
                confirmLabel = "同意并开启",
                onConfirm = {
                    showSmsRationale = false
                    onRequestRuntimePermissions()
                },
                onDismiss = { showSmsRationale = false }
            )
        }
    }
}
