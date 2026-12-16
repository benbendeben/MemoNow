package com.example.memonow.intake

import javax.inject.Inject
import javax.inject.Singleton

/**
 * 本机语义抽取（识别「第二路」）。
 *
 * 这里原先直连 ML Kit Entity Extraction 16.0.0-beta1。该 beta 构件与其 API 名称
 * （EntityExtraction.LANGUAGE_CHINESE / Text.from / ann.text 等）从未经过真实编译
 * 验证，任何一处名称不符都会让首次 Sync 或 Kotlin 编译直接失败。为确保工程可以
 * 稳定产出可安装的 debug APK，改为纯本机正则实现：
 *   - 不引入任何第三方 / beta 依赖，只用 Kotlin 标准库；
 *   - 产出 DATETIME / FLIGHT / ADDRESS / PHONE / MONEY 语义片段；
 *   - SmartParser 只用这些片段补「仍为空白」的字段，不覆盖 TextParser 的结果。
 *
 * 保留原类名、extract() 签名与 Hilt 注解，调用方（SmartParser / AddCardViewModel）
 * 无需改动。日后若要在真机上恢复 ML Kit 语义模型，先核对 ML Kit 当前版本的 API，只改本文件
 * 并在 app/build.gradle.kts 加回依赖即可。
 */
@Singleton
class EntityExtractor @Inject constructor() {

    suspend fun extract(text: String): List<Pair<String, String>> = buildList {
        SIMPLE_RULES.forEach { (type, re) ->
            re.findAll(text).forEach { m ->
                val v = m.value.trim()
                if (v.isNotEmpty()) add(type to v)
            }
        }
        ADDRESS_RULE.findAll(text).forEach { m ->
            val v = m.groupValues[1].trim()
            if (v.length >= 2) add("ADDRESS" to v)
        }
    }

    private companion object {
        val SIMPLE_RULES: List<Pair<String, Regex>> = listOf(
            "DATETIME" to Regex("""\d{1,2}\s*[:：]\s*\d{2}|\d{1,2}\s*月\s*\d{1,2}\s*日|\d{4}-\d{1,2}-\d{1,2}"""),
            "FLIGHT" to Regex("""\b[A-Z]{2}\d{2,4}\b"""),
            "PHONE" to Regex("""(?<!\d)1[3-9]\d{9}(?!\d)"""),
            "MONEY" to Regex("""[¥￥]\s*\d+(?:\.\d{1,2})?""")
        )
        val ADDRESS_RULE = Regex("""(?:请到|请至|地址[:：]?|位于|取件点[:：]?)\s*([^，,。;；\n]{2,30})""")
    }
}
