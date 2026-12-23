package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.TransactionEntity

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY transaction_at DESC, created_at DESC")
    fun getAll(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    fun getById(id: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE account_id = :accountId ORDER BY transaction_at DESC")
    fun getByAccount(accountId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE status = :status ORDER BY transaction_at DESC, created_at DESC")
    fun getByStatus(status: String): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE account_id = :accountId
          AND transaction_at BETWEEN :fromUtcMillis AND :toUtcMillis
        ORDER BY transaction_at DESC
        """,
    )
    fun findByAccountInWindow(
        accountId: String,
        fromUtcMillis: Long,
        toUtcMillis: Long,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE account_id = :accountId
          AND reference IS NOT NULL
          AND LOWER(TRIM(reference)) = LOWER(TRIM(:reference))
        LIMIT 5
        """,
    )
    fun findByAccountAndReference(
        accountId: String,
        reference: String,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT * FROM transactions
        WHERE account_id IN (:accountIds)
          AND status NOT IN ('REVERSED', 'REJECTED')
          AND amount_minor = :amountMinor
          AND (
            (:reference IS NOT NULL AND :reference != '' AND LOWER(TRIM(reference)) = LOWER(TRIM(:reference)))
            OR transaction_at BETWEEN :fromUtcMillis AND :toUtcMillis
          )
        ORDER BY transaction_at DESC
        """,
    )
    fun findPotentialDuplicates(
        accountIds: List<String>,
        amountMinor: Long,
        fromUtcMillis: Long,
        toUtcMillis: Long,
        reference: String?,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM transactions
            WHERE direction = 'DEBIT'
              AND status NOT IN ('REVERSED', 'REJECTED')
              AND amount_minor = :amountMinor
              AND (:excludeAccountId IS NULL OR account_id != :excludeAccountId)
              AND (
                transaction_at BETWEEN :fromUtcMillis AND :toUtcMillis
                OR (:reference IS NOT NULL AND :reference != '' AND LOWER(TRIM(reference)) = LOWER(TRIM(:reference)))
              )
        )
        """,
    )
    fun existsMatchingDebit(
        excludeAccountId: String?,
        amountMinor: Long,
        fromUtcMillis: Long,
        toUtcMillis: Long,
        reference: String?,
    ): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(transaction: TransactionEntity)

    @Update
    fun update(transaction: TransactionEntity)
}
