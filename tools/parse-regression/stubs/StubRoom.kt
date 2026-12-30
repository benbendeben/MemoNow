@file:Suppress("unused")
package androidx.room

/** Room 注解桩：CardEntity / CardDao 源码在纯 JVM 下编译用。 */
@Target(AnnotationTarget.CLASS)
annotation class Entity(val tableName: String = "", val indices: Array<Index> = [])

annotation class Index(val value: Array<String>, val unique: Boolean = false)

@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FIELD)
annotation class PrimaryKey(val autoGenerate: Boolean = false)

@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FIELD)
annotation class ColumnInfo(val defaultValue: String = "")

@Target(AnnotationTarget.CLASS)
annotation class Dao

@Target(AnnotationTarget.FUNCTION)
annotation class Query(val value: String)

@Target(AnnotationTarget.FUNCTION)
annotation class Insert(val onConflict: Int = 0)

@Target(AnnotationTarget.FUNCTION)
annotation class Update

@Target(AnnotationTarget.FUNCTION)
annotation class Delete

@Target(AnnotationTarget.FUNCTION)
annotation class Transaction

object OnConflictStrategy {
    const val REPLACE = 1
}
