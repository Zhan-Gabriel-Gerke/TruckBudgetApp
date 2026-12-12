package com.truckbudget.app.domain.model

/**
 * An income or expense category.
 *
 * @property id 0 while the category is not saved yet; never stored.
 * @property iconKey String identifier mapped to an icon in the UI layer; never a resource ID.
 * @property colorHex ARGB colour, for example `0xFF4CAF50`.
 * @property isArchived Soft-delete flag that keeps historical reports intact.
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val type: CategoryType,
    val iconKey: String,
    val colorHex: Long,
    val isArchived: Boolean = false,
)
