package com.example.memonow.extraction

import com.example.memonow.intake.EntityExtractor
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import javax.inject.Inject

/**
 * 抽取聚合层：把「正则」与「本机语义片段」两路合并。
 *
 * 2026-11-11 修订：
 *  - [regexOnly] / [smart] 支持 `forcedKind`：用户在「新建卡片」里手动选过类型后，
 *    识别填充必须按该类型解析，**不得**用自动推断结果覆盖用户的选择。
 *  - 第二路补强只填「该类型确实声明、且仍为空」的字段。旧版会往结果里塞
 *    「电话」「航班号」「地址」等当前类型并不存在的键，或把任意日期当成时间填，
 *    这正是识别填充错填的来源之一。地址统一交给 [TextParser] 的专用规则处理。
 */
data class ParsedResult(
    val kind: CardKind,
    val fields: Map<String, String>,
    val startAt: Long?,
    val hints: List<String> = emptyList()
)

class SmartParser @Inject constructor(
    private val entityExtractor: EntityExtractor
) {
    /** 纯正则（同步、即时），无网络/无模型时也能用。
     *  @param forcedKind 非空时按该类型解析，跳过自动类型推断。 */
    fun regexOnly(raw: String, forcedKind: CardKind? = null): ParsedResult {
        val kind = forcedKind ?: TextParser.detectKind(raw)
        val fields = TextParser.parse(kind, raw)
        return ParsedResult(kind, fields, TextParser.parseTime(pickTime(fields)))
    }

    /** 正则 + 语义片段双路（异步）。同样支持锁定类型。 */
    suspend fun smart(raw: String, forcedKind: CardKind? = null): ParsedResult {
        val base = regexOnly(raw, forcedKind)
        val fields = base.fields.toMutableMap()
        val labels = Card.FIELD_LABELS[base.kind].orEmpty()
        val hints = mutableListOf<String>()
        try {
            val entities = entityExtractor.extract(raw)
            for ((type, value) in entities) {
                val target = when (type) {
                    // 只往「该类型声明过的字段」补，绝不凭空造字段
                    "DATETIME" -> labels.firstOrNull {
                        it.contains("时间") || it.contains("日") || it.contains("场次")
                    }
                    "FLIGHT" -> "航班号"
                    else -> null
                }
                if (target == null || target !in labels) continue
                if (fields[target].isNullOrBlank()) {
                    fields[target] = value
                    hints += "识别到${target} $value"
                }
            }
        } catch (_: Exception) {
            // 语义片段抽取失败不影响正则结果
        }
        val startAt = base.startAt ?: TextParser.parseTime(pickTime(fields))
        return ParsedResult(base.kind, fields, startAt, hints)
    }

    private fun pickTime(fields: Map<String, String>): String? =
        fields.entries.firstOrNull { (k, _) ->
            k.contains("时间") || k.contains("日") || k.contains("场次") || k.contains("限")
        }?.value
            ?: fields["时间"] ?: fields["目标时间"] ?: fields["发车时间"] ?: fields["有效期"]
}
