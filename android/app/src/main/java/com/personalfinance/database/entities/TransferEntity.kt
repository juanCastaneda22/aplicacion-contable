package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["debit_transaction_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["credit_transaction_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["debit_transaction_id"], name = "idx_transfers_debit"),
        Index(value = ["credit_transaction_id"], name = "idx_transfers_credit"),
    ],
)
data class TransferEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "debit_transaction_id")
    val debitTransactionId: String,
    @ColumnInfo(name = "credit_transaction_id")
    val creditTransactionId: String,
    @ColumnInfo(name = "status")
    val status: String, // SUGGESTED | CONFIRMED | REJECTED
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
