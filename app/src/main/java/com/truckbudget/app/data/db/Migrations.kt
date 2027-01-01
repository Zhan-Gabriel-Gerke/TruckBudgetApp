package com.truckbudget.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds repeating entries. The SQL is the one in `app/schemas/.../2.json`; no row is touched. */
internal object Migration1To2 : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `recurring_rules` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `type` TEXT NOT NULL,
              `amount_minor` INTEGER NOT NULL,
              `account_id` INTEGER NOT NULL,
              `target_account_id` INTEGER,
              `target_amount_minor` INTEGER,
              `category_id` INTEGER,
              `note` TEXT,
              `frequency` TEXT NOT NULL,
              `anchor_epoch_day` INTEGER NOT NULL,
              `next_epoch_day` INTEGER NOT NULL,
              `created_at_utc` INTEGER NOT NULL,
              FOREIGN KEY(`account_id`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
              FOREIGN KEY(`target_account_id`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
              FOREIGN KEY(`category_id`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent(),
        )
        listOf("account_id", "target_account_id", "category_id").forEach { column ->
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_recurring_rules_$column` ON `recurring_rules` (`$column`)",
            )
        }
    }
}
