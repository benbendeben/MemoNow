package com.example.memonow.intake

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 收件箱本地持久化：App 私有目录里的一个小 JSON 文件。
 * 只保存文本、识别结果与图片 URI，不复制图片本体；进程重启后待确认草稿仍在。
 */
object InboxStore {
    private const val FILE_NAME = "memonow_inbox.json"

    private fun file(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun load(ctx: Context): List<CapturedItem> = runCatching {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        val arr = JSONArray(f.readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val fields = mutableMapOf<String, String>()
            o.optJSONObject("fields")?.let { fo ->
                fo.keys().forEach { k -> fields[k] = fo.optString(k, "") }
            }
            CapturedItem(
                id = o.optString("id"),
                source = o.optString("source"),
                pkg = o.optString("pkg"),
                text = o.optString("text"),
                imageUri = o.optString("imageUri").takeIf { it.isNotBlank() },
                stamp = o.optLong("stamp", System.currentTimeMillis()),
                state = runCatching {
                    DraftState.valueOf(o.optString("state", DraftState.NEW.name))
                }.getOrDefault(DraftState.NEW),
                kind = o.optString("kind"),
                fields = fields,
                ocrText = o.optString("ocrText"),
                note = o.optString("note")
            )
        }
    }.getOrDefault(emptyList())

    /**
     * 写盘串行 + 原子替换（修复「并发写盘导致草稿丢失」）：
     *  - @Synchronized 杜绝多个协程同时写同一文件造成内容交叠；
     *  - 先写同目录 .tmp 再 renameTo，读方只会看到「旧完整文件」或「新完整文件」，
     *    绝不会读到写了一半的 JSON（旧实现 writeText 会先截断，中途异常即整份草稿丢失）。
     */
    @Synchronized
    fun save(ctx: Context, items: List<CapturedItem>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { item ->
                val fo = JSONObject()
                item.fields.forEach { (k, v) -> fo.put(k, v) }
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("source", item.source)
                    put("pkg", item.pkg)
                    put("text", item.text)
                    put("imageUri", item.imageUri.orEmpty())
                    put("stamp", item.stamp)
                    put("state", item.state.name)
                    put("kind", item.kind)
                    put("fields", fo)
                    put("ocrText", item.ocrText)
                    put("note", item.note)
                })
            }
            val target = file(ctx)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(target)) {
                // 极少数文件系统不支持覆盖 rename：退回直接写，并清掉临时文件
                target.writeText(arr.toString())
                tmp.delete()
            }
        }
    }
}
