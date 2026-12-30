package com.example.memonow.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.memonow.intake.SmsIntake
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Dao
interface CardDao {
    // 已完成 / 已延后的卡片沉到列表底部，未完成的按时间升序
    @Query(
        "SELECT * FROM cards ORDER BY " +
            "CASE WHEN status = 'DONE' THEN 2 WHEN status = 'SNOOZED' THEN 1 ELSE 0 END, " +
            "COALESCE(startAt, createdAt) ASC"
    )
    fun observeAll(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards")
    suspend fun getAll(): List<CardEntity>

    /**
     * 桌面小组件专用：所有「未完成」卡片（口径与 App 内 isActive() 一致：status != DONE）。
     * 不按日期过滤 —— 没确认收货就一直挂在桌面；SNOOZED 沉到末尾，其余按到期/创建时间升序。
     * 直接下推到 SQL，避免小组件侧再拉全表到内存过滤。
     */
    @Query(
        "SELECT * FROM cards WHERE status != 'DONE' ORDER BY " +
            "CASE WHEN status = 'SNOOZED' THEN 1 ELSE 0 END, " +
            "COALESCE(startAt, createdAt) ASC"
    )
    suspend fun getUnfinished(): List<CardEntity>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun getById(id: Long): CardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: CardEntity): Long

    /**
     * 短信入库原子去重：查重与插入在同一 Room 事务内完成，
     * 避免 SmsReceiver 广播与通知栏兜底并发时「getAll→判定→insert」双双通过。
     * 重复返回 null，成功返回新行 id。
     */
    @Transaction
    suspend fun insertIfNoSmsDuplicate(
        entity: CardEntity,
        key: String,
        dayStart: Long,
        dayEnd: Long
    ): Long? {
        val duplicate = getAll().any { old ->
            old.kind == "PARCEL" &&
                old.createdAt in dayStart..dayEnd &&
                SmsIntake.dedupeKey(
                    runCatching { Json.decodeFromString<Map<String, String>>(old.fieldsJson) }
                        .getOrDefault(emptyMap()),
                    old.createdAt
                ) == key
        }
        return if (duplicate) null else insert(entity)
    }

    @Update
    suspend fun update(entity: CardEntity)

    @Delete
    suspend fun delete(entity: CardEntity)
}
