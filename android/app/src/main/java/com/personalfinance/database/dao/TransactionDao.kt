package com.personalfinance.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.TransactionEntity

data class AccountDirectionTotal(
    @ColumnInfo(name = "account_id")
    val accountId: String,
    @ColumnInfo(name = "direction")
    val direction: String,
    @ColumnInfo(name = "total_minor")
    val totalMinor: Long,
)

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
        WHERE status = 'CONFIRMED'
          AND (:fromUtcMillis IS NULL OR transaction_at >= :fromUtcMillis)
          AND (:toUtcMillis IS NULL OR transaction_at <= :toUtcMillis)
        ORDER BY transaction_at DESC, created_at DESC
        """,
    )
    fun getConfirmedInRange(
        fromUtcMillis: Long?,
        toUtcMillis: Long?,
    ): List<TransactionEntity>

    @Query(
        """
        SELECT t.account_id AS account_id,
               t.direction AS direction,
               COALESCE(SUM(t.amount_minor), 0) AS total_minor
        FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE t.status = 'CONFIRMED'
          AND t.transaction_at >= a.cutoff_date
          AND (:includeArchived = 1 OR a.status = 'ACTIVE')
        GROUP BY t.account_id, t.direction
        """,
    )
    fun sumConfirmedByAccountAfterCutoff(includeArchived: Boolean): List<AccountDirectionTotal>

    @Query(
        """
        SELECT t.direction AS direction,
               COALESCE(SUM(t.amount_minor), 0) AS total_minor,
               t.account_id AS account_id
        FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE t.account_id = :accountId
          AND t.status = 'CONFIRMED'
          AND t.transaction_at >= a.cutoff_date
        GROUP BY t.account_id, t.direction
        """,
    )
    fun sumConfirmedForSingleAccountAfterCutoff(accountId: String): List<AccountDirectionTotal>

    @Query(
        """
        SELECT t.* FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE (:includeArchivedAccounts = 1 OR a.status = 'ACTIVE')
          AND (:bankCode IS NULL OR UPPER(a.bank_code) = UPPER(:bankCode))
          AND (:accountId IS NULL OR t.account_id = :accountId)
          AND (:categoryId IS NULL OR t.category_id = :categoryId)
          AND (:type IS NULL OR t.type = :type)
          AND (:status IS NULL OR t.status = :status)
          AND (:fromUtcMillis IS NULL OR t.transaction_at >= :fromUtcMillis)
          AND (:toUtcMillis IS NULL OR t.transaction_at <= :toUtcMillis)
          AND (
            :search IS NULL OR :search = ''
            OR LOWER(t.description) LIKE '%' || LOWER(:search) || '%'
            OR (t.reference IS NOT NULL AND LOWER(t.reference) LIKE '%' || LOWER(:search) || '%')
          )
        ORDER BY t.transaction_at DESC, t.created_at DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun queryFilteredTransactions(
        includeArchivedAccounts: Boolean,
        bankCode: String?,
        accountId: String?,
        categoryId: String?,
        type: String?,
        status: String?,
        fromUtcMillis: Long?,
        toUtcMillis: Long?,
        search: String?,
        limit: Int,
        offset: Int,
    ): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE category_id = :categoryId")
    fun countByCategoryId(categoryId: String): Int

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
