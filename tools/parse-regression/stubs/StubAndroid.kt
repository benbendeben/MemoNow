@file:Suppress("unused")
package android.content

/** 纯 JVM 回归台用最小 Android 桩：只满足 DraftRecognizer / CardRepository 的编译与运行。 */
open class Context {
    val applicationContext: Context get() = this
}
