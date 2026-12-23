package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transaction_sources",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transaction_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["transaction_id"], name = "idx_tx_sources_transaction_id"),
        Index(
            value = ["source_type", "source_identifier"],
            unique = true,
            name = "idx_tx_sources_unique_origin",
        ),
    ],
)
data class TransactionSourceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "transaction_id")
    val transactionId: String,
    @ColumnInfo(name = "source_type")
    val sourceType: String, // MANUAL | NOTIFICATION | IMPORT_CSV | IMPORT_PDF | IMPORT_XLSX | RECONCILIATION
    @ColumnInfo(name = "source_identifier")
    val sourceIdentifier: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
