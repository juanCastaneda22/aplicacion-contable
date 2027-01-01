package com.personalfinance.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "accounts",
    foreignKeys = [
        ForeignKey(
            entity = BankEntity::class,
            parentColumns = ["code"],
            childColumns = ["bank_code"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["bank_code"], name = "idx_accounts_bank_code")],
)
data class AccountEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "bank_code")
    val bankCode: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "product_type")
    val productType: String, // SAVINGS | DEPOSIT | CREDIT_CARD
    @ColumnInfo(name = "initial_balance_minor")
    val initialBalanceMinor: Long,
    @ColumnInfo(name = "cutoff_date")
    val cutoffDate: Long, // UTC epoch millis
    @ColumnInfo(name = "currency")
    val currency: String = "COP",
    @ColumnInfo(name = "status")
    val status: String = "ACTIVE", // ACTIVE | ARCHIVED
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    /** Credit-card statement closing day of month (1..31), null when not configured. */
    @ColumnInfo(name = "billing_closing_day")
    val billingClosingDay: Int? = null,
    /** Credit-card payment due day of month (1..31), null when not configured. */
    @ColumnInfo(name = "payment_due_day")
    val paymentDueDay: Int? = null,
    /** Whether 4x1000 (GMF) tax applies to outgoing movements from this bank/deposit account. */
    @ColumnInfo(name = "gmf_enabled", defaultValue = "0")
    val gmfEnabled: Boolean = false,
)
