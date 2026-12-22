package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "imports",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["account_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["account_id"], name = "idx_imports_account_id"),
        Index(value = ["file_hash_sha256"], unique = true, name = "idx_imports_file_hash"),
    ],
)
data class ImportEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "file_format")
    val fileFormat: String, // CSV | PDF | XLSX
    @ColumnInfo(name = "file_hash_sha256")
    val fileHashSha256: String,
    @ColumnInfo(name = "status")
    val status: String, // PREVIEW | COMPLETED | FAILED
    @ColumnInfo(name = "imported_count")
    val importedCount: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
