package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reconciliations",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["adjustment_transaction_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["account_id"], name = "idx_reconciliations_account_id"),
        Index(value = ["adjustment_transaction_id"], name = "idx_reconciliations_adjustment_tx"),
    ],
)
data class ReconciliationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "reconciled_at")
    val reconciledAt: Long,
    @ColumnInfo(name = "real_balance_minor")
    val realBalanceMinor: Long,
    @ColumnInfo(name = "calculated_balance_minor")
    val calculatedBalanceMinor: Long,
    @ColumnInfo(name = "difference_minor")
    val differenceMinor: Long,
    @ColumnInfo(name = "adjustment_transaction_id")
    val adjustmentTransactionId: String? = null,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
