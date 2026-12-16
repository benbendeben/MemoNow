package com.example.memonow.intake

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
// 已按 Google Maven 上 16.0.1 构件的实际 classes.jar 核对：
// com.google.mlkit.vision.text.TextRecognition            -> play-services-mlkit-text-recognition-common
// com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions -> play-services-mlkit-text-recognition-chinese
// com.google.mlkit.vision.common.InputImage              -> com.google.mlkit:vision-common
// 下面两个 import 的包名是正确的，不要改动。
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.TextRecognition
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 设备端 OCR（ML Kit 中文模型）。文字不离开本机，全程在本机完成识别。
 *
 * 2026-11-15 修复「拼音注音体截图识别乱码」：这类截图里每个汉字上方都叠了一行
 * 拼音小字，ML Kit 会把注音和汉字混着读，正文汉字被认成形近的乱码字（如
 * 「到义和镇大街」→「关舍…昌敢龍尊」）。字符在识别阶段就已丢失，文本清洗无法还原。
 * 参考 GitHub 上 OCR 项目（PaddleOCR / ML Kit 实践）通行的「结构化结果 + 行级筛选」做法：
 * 利用 ML Kit 每个 Line 的 boundingBox 行高，先剔除明显矮于正文的注音行，减少噪声干扰。
 *
 * 关键保护：只有整屏出现 >= 2 行拼音注音时才启用行级筛选；普通截图（用户实测
 * 「正常文本识别正确」的那类）完全沿用旧路径 result.text，零改动、零误伤。
 * 不引入新依赖、不放大 APK、不需要联网下载模型。
 */
class OcrRecognizer @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client = TextRecognition.getClient(
        ChineseTextRecognizerOptions.Builder().build()
    )

    suspend fun recognize(uri: Uri): String = suspendCancellableCoroutine { cont ->
        // InputImage 的 API 是 fromFilePath(Context, Uri)（会抛 IOException），没有 fromUri。
        // 这里显式捕获并把失败回传给协程，避免异常逃逸导致调用方进程崩溃。
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (e: Exception) {
            if (cont.isActive) cont.resumeWithException(e)
            return@suspendCancellableCoroutine
        }
        client.process(image)
            .addOnSuccessListener { result ->
                val raw = result.text
                // 拼音注音体：按行高剔除注音小字行，再交给整行噪声清洗。
                // pickMainLines 内部保证「筛空则回退全保留」，绝不静默清空。
                val structured = if (OcrTextCleaner.pinyinLineCount(raw) >= 2) {
                    val lines = result.textBlocks.flatMap { block ->
                        block.lines.map { line -> line.text to (line.boundingBox?.height() ?: 0) }
                    }
                    OcrTextCleaner.pickMainLines(lines)
                } else {
                    raw
                }
                if (cont.isActive) cont.resume(OcrTextCleaner.clean(structured))
            }
            .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
    }
}
