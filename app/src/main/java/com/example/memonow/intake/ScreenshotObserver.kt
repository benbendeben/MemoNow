package com.example.memonow.intake

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * 截屏监听。
 * 监听公共 Pictures/Screenshots：新图片 → 自动设备端 OCR → 自动识别成草稿 → 收件箱待确认。
 * 用 FileProvider 生成 content:// URI，避免 Android 7+ 的 file:// 曝光与分区存储读取问题。
 * 仅读公共目录，无需 READ_SMS；读取图片本身在 13+ 需 READ_MEDIA_IMAGES（清单已声明）。
 */
object ScreenshotObserver {
    private var observer: FileObserver? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val imageExt = Regex("\\.(png|jpe?g|webp)$", RegexOption.IGNORE_CASE)

    @Suppress("DEPRECATION")
    fun start(context: Context) {
        if (observer != null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return // FileObserver(String,Int) 需 API 29+
        val ctx = context.applicationContext
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Screenshots"
        )
        if (!dir.exists() || !dir.isDirectory) return

        observer = object : FileObserver(dir.absolutePath, CREATE) {
            override fun onEvent(event: Int, path: String?) {
                val name = path ?: return
                if (!imageExt.containsMatchIn(name)) return
                scope.launch { handleNewFile(ctx, dir, name) }
            }
        }
        observer?.startWatching()
    }

    private suspend fun handleNewFile(ctx: Context, dir: File, name: String) {
        // CREATE 事件早于写完，稍等并确认文件稳定
        delay(1200)
        val file = File(dir, name)
        if (!file.isFile || file.length() < 1024) return

        val uri = runCatching {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file).toString()
        }.getOrElse { Uri.fromFile(file).toString() }

        // 同一张截图可能触发多次 CREATE，15 秒内不重复入箱
        val duplicate = NotificationInbox.items.value.any {
            it.imageUri == uri && System.currentTimeMillis() - it.stamp < 15_000
        }
        if (duplicate) return

        val item = CapturedItem(source = "截屏", text = "", imageUri = uri)
        NotificationInbox.add(item)

        // 截屏不经过来源过滤（无包名），这里只看「自动出草稿」总开关
        if (!AutoCapturePrefs.shouldAutoDraft(ctx)) return
        val (ocrText, result) = DraftRecognizer.fromImage(ctx, Uri.parse(uri))
        val draft = item.copy(
            state = if (result.usable) DraftState.READY else DraftState.SKIPPED,
            kind = result.kind,
            fields = result.fields,
            ocrText = ocrText,
            note = result.reason
        )
        NotificationInbox.update(draft)
        if (draft.state == DraftState.READY) DraftNotifier.notify(ctx, draft)
    }

    fun stop() {
        observer?.stopWatching()
        observer = null
    }
}
