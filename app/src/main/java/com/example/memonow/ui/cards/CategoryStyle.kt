package com.example.memonow.ui.cards

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.memonow.model.CardKind

/**
 * 16 类类别图标（B11）：简洁矢量图标，与 Card.CATEGORY_THEME_IDS 一一对应。
 * 主题色取自现有 18 种双字主题色，不新增主题、不改已有卡片数据。
 */
val CATEGORY_ICONS: Map<CardKind, ImageVector> = mapOf(
    CardKind.PARCEL to Icons.Filled.LocalShipping,
    CardKind.MEAL to Icons.Filled.Restaurant,
    CardKind.QUEUE to Icons.Filled.FormatListNumbered,
    CardKind.TRAIN to Icons.Filled.DirectionsTransit,
    CardKind.FLIGHT to Icons.Filled.Flight,
    CardKind.PARKING to Icons.Filled.LocalParking,
    CardKind.MOVIE to Icons.Filled.Movie,
    CardKind.CONCERT to Icons.Filled.MusicNote,
    CardKind.MATCH to Icons.Filled.SportsSoccer,
    CardKind.REMINDER to Icons.Filled.Notifications,
    CardKind.CHECKIN to Icons.Filled.EventAvailable,
    CardKind.DATE to Icons.Filled.Favorite,
    CardKind.ANNIVERSARY to Icons.Filled.Cake,
    CardKind.VACCINE to Icons.Filled.MedicalServices,
    CardKind.SHOPPING to Icons.Filled.ShoppingBag,
    CardKind.CREDIT to Icons.Filled.CreditCard
)

/** 自定义类别（以提醒类存储）使用通用标签图标 */
val CUSTOM_CATEGORY_ICON: ImageVector = Icons.AutoMirrored.Filled.Label

fun categoryIcon(kind: CardKind, customCategory: String? = null): ImageVector =
    if (!customCategory.isNullOrBlank()) CUSTOM_CATEGORY_ICON
    else CATEGORY_ICONS[kind] ?: CUSTOM_CATEGORY_ICON
