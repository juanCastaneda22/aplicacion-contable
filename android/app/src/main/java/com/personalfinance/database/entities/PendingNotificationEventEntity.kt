package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Encrypted local inbox for bank notification events that could not be auto-confirmed
 * (e.g. missing amount, unvalidated format, missing/ambiguous account, unknown direction).
 * Never alters account balances until explicitly resolved into a confirmed TransactionEntity.
 */
@Entity(
    tableName = "pending_notification_events",
    indices = [
        Index(
            value = ["source_identifier", "content_hash"],
            unique = true,
            name = "idx_pending_notif_source_hash",
        ),
        Index(
            value = ["status", "posted_at_utc_millis"],
            name = "idx_pending_notif_status_date",
        ),
        Index(
            value = ["bank_code"],
            name = "idx_pending_notif_bank",
        ),
    ],
)
data class PendingNotificationEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "bank_code")
    val bankCode: String,
    @ColumnInfo(name = "package_name")
    val packageName: String,
    @ColumnInfo(name = "source_identifier")
    val sourceIdentifier: String,
    @ColumnInfo(name = "content_hash")
    val contentHash: String,
    @ColumnInfo(name = "detected_direction")
    val detectedDirection: String? = null, // CREDIT | DEBIT | null
    @ColumnInfo(name = "detected_type")
    val detectedType: String? = null, // INCOME | EXPENSE | TRANSFER | REFUND | null
    @ColumnInfo(name = "detected_amount_minor")
    val detectedAmountMinor: Long? = null,
    @ColumnInfo(name = "suggested_account_id")
    val suggestedAccountId: String? = null,
    @ColumnInfo(name = "suggested_category_id")
    val suggestedCategoryId: String? = null,
    @ColumnInfo(name = "product_hint")
    val productHint: String? = null,
    @ColumnInfo(name = "redacted_summary")
    val redactedSummary: String,
    @ColumnInfo(name = "reference")
    val reference: String? = null,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "status")
    val status: String = "PENDING", // PENDING | RESOLVED | DISMISSED
    @ColumnInfo(name = "resolved_transaction_id")
    val resolvedTransactionId: String? = null,
    @ColumnInfo(name = "notification_id")
    val notificationId: Int,
    @ColumnInfo(name = "posted_at_utc_millis")
    val postedAtUtcMillis: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
