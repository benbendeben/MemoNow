package com.example.memonow.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.memonow.model.Card
import com.example.memonow.model.CardKind
import com.example.memonow.model.CardStatus
import com.example.memonow.model.ShowMode
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String,
    val fieldsJson: String,
    val startAt: Long?,
    val endAt: Long?,
    val showMode: String,
    val themeId: String,
    val createdAt: Long,
    val done: Boolean,
    // 迁移脚本里这两列带 DEFAULT，Entity 必须同步声明 defaultValue，
    // 否则 Room 打开升级后的库时会因 TableInfo.defaultValue 不一致抛异常。
    @ColumnInfo(defaultValue = "'PENDING'")
    val status: String = CardStatus.PENDING.name,
    val doneAt: Long? = null,
    val snoozeUntil: Long? = null,
    @ColumnInfo(defaultValue = "1")
    val today: Boolean = true,
    @ColumnInfo(defaultValue = "0")
    val pinned: Boolean = false
)

fun Card.toEntity(): CardEntity = CardEntity(
    id = id,
    kind = kind.name,
    title = title,
    fieldsJson = Json.encodeToString(fields),
    startAt = startAt,
    endAt = endAt,
    showMode = showMode.name,
    themeId = themeId,
    createdAt = createdAt,
    done = status == CardStatus.DONE,
    status = status.name,
    doneAt = doneAt,
    snoozeUntil = snoozeUntil,
    today = today,
    pinned = pinned
)

fun CardEntity.toCard(): Card = Card(
    id = id,
    // 历史库里可能存着已下线类型（待办 / 文本 / 倒计时…）；用安全解析回落，
    // 否则 valueOf 抛异常会让整张列表读取失败。
    kind = Card.kindOf(kind),
    title = title,
    fields = runCatching { Json.decodeFromString<Map<String, String>>(fieldsJson) }.getOrDefault(emptyMap()),
    startAt = startAt,
    endAt = endAt,
    showMode = ShowMode.valueOf(showMode),
    themeId = themeId,
    createdAt = createdAt,
    done = done,
    status = runCatching { CardStatus.valueOf(status) }.getOrDefault(CardStatus.PENDING),
    doneAt = doneAt,
    snoozeUntil = snoozeUntil,
    today = today,
    pinned = pinned
)
