package com.personalfinance.database.migrations

import androidx.room.migration.Migration

/**
 * Versioned database migrations registry.
 * Destructive migrations are intentionally disabled to prevent loss of financial history.
 */
object DatabaseMigrations {
    val ALL: Array<Migration> = emptyArray()
}
