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

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(transaction: TransactionEntity)

    @Update
    fun update(transaction: TransactionEntity)
}
