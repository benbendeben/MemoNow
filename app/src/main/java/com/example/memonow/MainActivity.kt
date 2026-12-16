package com.example.memonow

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.example.memonow.ui.MemoNowApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /**
     * RECEIVE_SMS（全版本）与 Android 13+ 的 POST_NOTIFICATIONS / READ_MEDIA_IMAGES 都是危险权限，
     * 只在清单声明不会生效：不申请的话「短信实时识别」「草稿提示」「实时活动通知」「截屏 OCR」
     * 都会静默失效。允许稍后再开，不阻塞主界面、不重复弹窗。
     *
     * 【合规 · 勿回退】调用时机已改为「首次同意《隐私政策》→ 权限场景化告知并确认」之后，
     * 由 MemoNowApp 的 onRequestRuntimePermissions 回调触发，不再在 onCreate 里直接调。
     */
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 允许稍后再开；不阻塞主界面，也不重复弹窗 */ }

    /** 分享内容用 Compose 状态持有：singleTop 复用本 Activity 时，onNewIntent 更新即可跳新建页。 */
    private val sharedInput = mutableStateOf(SharedInput())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 【合规 · 勿回退】不再在 onCreate 直接申请运行时权限：
        // 必须等用户首次启动主动同意《隐私政策》，并在「权限场景化告知」里再次确认后，
        // 才由 onRequestRuntimePermissions 申请。同意之前不申请任何权限、不渲染主界面。
        sharedInput.value = readSharedIntent(intent)
        // 配色统一由 MemoNowApp 内的 MemoNowTheme 提供；外层若再套默认 MaterialTheme 会造成背景色差
        setContent {
            val shared = sharedInput.value
            MemoNowApp(
                sharedText = shared.text,
                sharedImage = shared.image,
                onExitApp = { finish() },
                onRequestRuntimePermissions = { requestRuntimePermissionsIfNeeded() }
            )
        }
    }

    /** App 已在前台时再次从系统分享：复用本 Activity 并刷新内容，避免叠出多个实例。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sharedInput.value = readSharedIntent(intent)
    }

    private fun requestRuntimePermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        // RECEIVE_SMS 在所有版本都是危险权限，必须运行时申请。被拒时短信实时识别静默失效，
        // 通知栏 / 截屏 / 手动新建照常可用，不阻塞主界面。
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) needed += Manifest.permission.RECEIVE_SMS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed += listOf(
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.READ_MEDIA_IMAGES
            ).filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
        }
        val distinct = needed.distinct().toTypedArray()
        if (distinct.isNotEmpty()) permissionLauncher.launch(distinct)
    }

    /** 处理系统分享进来的文字 / 图片，作为录入入口 */
    private fun readSharedIntent(intent: Intent?): SharedInput {
        if (intent?.action != Intent.ACTION_SEND) return SharedInput()
        val input = when {
            intent.type == "text/plain" ->
                SharedInput(text = intent.getStringExtra(Intent.EXTRA_TEXT))
            intent.type?.startsWith("image/") == true -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                SharedInput(image = uri?.toString())
            }
            else -> SharedInput()
        }
        // 消费掉这次分享：旋转等配置变更重建 Activity 时不会重复跳新建页
        intent.action = null
        return input
    }
}

/** 分享进来的内容（文字或图片 Uri 字符串），为空表示普通启动 */
private data class SharedInput(val text: String? = null, val image: String? = null)
