package com.truckbudget.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.truckbudget.app.domain.model.CategoryType

/** An income or expense category. */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val type: CategoryType,
    /** String identifier mapped to an icon in the UI layer; never a resource ID. */
    @ColumnInfo(name = "icon_key")
    val iconKey: String,
    /** ARGB colour value, for example `0xFF4CAF50`. */
    @ColumnInfo(name = "color_hex")
    val colorHex: Long,
    /** Soft-delete flag that keeps historical reports intact. */
    @ColumnInfo(name = "is_archived")
    val isArchived: Boolean = false,
)
