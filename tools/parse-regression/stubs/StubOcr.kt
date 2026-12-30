@file:Suppress("unused", "UNUSED_PARAMETER")
package com.example.memonow.intake

import android.content.Context
import android.net.Uri

/** ML Kit OCR 桩：DraftRecognizer.fromText 不依赖它，只满足编译。 */
class OcrRecognizer(context: Context) {
    suspend fun recognize(uri: Uri): String = ""
}
