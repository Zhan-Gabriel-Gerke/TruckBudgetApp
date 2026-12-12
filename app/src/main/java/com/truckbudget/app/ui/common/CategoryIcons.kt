package com.truckbudget.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalGroceryStore
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Work
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Maps a category's stored `icon_key` string to a Material icon. The database never holds a
 * resource id; unknown keys get [FALLBACK], so a category from a newer backup still shows.
 */
object CategoryIcons {

    val FALLBACK: ImageVector = Icons.AutoMirrored.Outlined.Label

    private val byKey: Map<String, ImageVector> = mapOf(
        "ic_groceries" to Icons.Outlined.LocalGroceryStore,
        "ic_dining" to Icons.Outlined.Restaurant,
        "ic_transport" to Icons.Outlined.DirectionsBus,
        "ic_housing" to Icons.Outlined.Home,
        "ic_utilities" to Icons.Outlined.Lightbulb,
        "ic_health" to Icons.Outlined.LocalHospital,
        "ic_entertainment" to Icons.Outlined.TheaterComedy,
        "ic_shopping" to Icons.Outlined.ShoppingBag,
        "ic_travel" to Icons.Outlined.Flight,
        "ic_education" to Icons.Outlined.School,
        "ic_fees" to Icons.AutoMirrored.Outlined.ReceiptLong,
        "ic_gifts" to Icons.Outlined.CardGiftcard,
        "ic_subscriptions" to Icons.Outlined.Subscriptions,
        "ic_other_expense" to Icons.Outlined.Category,
        "ic_salary" to Icons.Outlined.Work,
        "ic_freelance" to Icons.Outlined.Computer,
        "ic_bonus" to Icons.Outlined.EmojiEvents,
        "ic_refunds" to Icons.AutoMirrored.Outlined.Undo,
        "ic_investments" to Icons.AutoMirrored.Outlined.TrendingUp,
        "ic_other_income" to Icons.Outlined.Savings,
    )

    fun forKey(iconKey: String?): ImageVector = iconKey?.let(byKey::get) ?: FALLBACK
}
