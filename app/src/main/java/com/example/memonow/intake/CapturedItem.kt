package com.example.memonow.intake

import java.util.UUID

/** 草稿状态：NEW=刚捕获还没识别，READY=已在本机识别成草稿待确认，SKIPPED=没识别出可用字段 */
enum class DraftState { NEW, READY, SKIPPED }

/**
 * 从通知 / 短信通知 / 截屏捕获到的条目。
 * 自动识别只写 kind / fields / state，绝不直接写入卡片表；用户点「确认入库」才会建卡。
 */
data class CapturedItem(
    val id: String = UUID.randomUUID().toString(),
    val source: String,
    val pkg: String = "",                 // 来源包名，用于白名单
    val text: String = "",
    val imageUri: String? = null,         // 截图的 content:// URI
    val stamp: Long = System.currentTimeMillis(),
    val state: DraftState = DraftState.NEW,
    val kind: String = "",                // CardKind.name
    val fields: Map<String, String> = emptyMap(),
    val ocrText: String = "",             // 截图 OCR 出的原文，便于核对
    val note: String = ""
)
