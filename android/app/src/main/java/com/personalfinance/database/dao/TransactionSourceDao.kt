package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalfinance.database.entities.TransactionSourceEntity

@Dao
interface TransactionSourceDao {
    @Query("SELECT * FROM transaction_sources WHERE transaction_id = :transactionId ORDER BY created_at ASC")
    fun getByTransaction(transactionId: String): List<TransactionSourceEntity>

    @Query("SELECT * FROM transaction_sources WHERE transaction_id IN (:transactionIds)")
    fun getByTransactionIds(transactionIds: List<String>): List<TransactionSourceEntity>

    @Query("SELECT * FROM transaction_sources")
    fun getAll(): List<TransactionSourceEntity>

    @Query(
        "SELECT * FROM transaction_sources WHERE source_type = :sourceType AND source_identifier = :sourceIdentifier LIMIT 1",
    )
    fun findByOrigin(sourceType: String, sourceIdentifier: String): TransactionSourceEntity?

    @Query("SELECT * FROM transaction_sources WHERE payload_hash = :payloadHash LIMIT 1")
    fun findByPayloadHash(payloadHash: String): TransactionSourceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(source: TransactionSourceEntity)
}
