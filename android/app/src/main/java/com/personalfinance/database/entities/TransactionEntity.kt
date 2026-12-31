package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["account_id", "transaction_at"], name = "idx_transactions_account_date"),
        Index(value = ["type"], name = "idx_transactions_type"),
        Index(value = ["category_id"], name = "idx_transactions_category"),
        Index(value = ["status", "transaction_at"], name = "idx_transactions_status_date"),
    ],
)
data class TransactionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "category_id")
    val categoryId: String?,
    @ColumnInfo(name = "direction")
    val direction: String, // CREDIT | DEBIT
    @ColumnInfo(name = "type")
    val type: String, // INCOME | EXPENSE | TRANSFER | REFUND | ADJUSTMENT
    @ColumnInfo(name = "amount_minor")
    val amountMinor: Long,
    @ColumnInfo(name = "currency")
    val currency: String = "COP",
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "reference")
    val reference: String? = null,
    @ColumnInfo(name = "transaction_at")
    val transactionAt: Long, // UTC epoch millis
    @ColumnInfo(name = "status")
    val status: String = "PENDING", // PENDING | CONFIRMED | REVERSED | REJECTED
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
