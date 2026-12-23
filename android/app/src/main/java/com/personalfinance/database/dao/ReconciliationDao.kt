package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalfinance.database.entities.ReconciliationEntity

@Dao
interface ReconciliationDao {
    @Query("SELECT * FROM reconciliations WHERE account_id = :accountId ORDER BY reconciled_at DESC")
    fun getByAccount(accountId: String): List<ReconciliationEntity>

    @Query("SELECT * FROM reconciliations ORDER BY reconciled_at DESC")
    fun getAll(): List<ReconciliationEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entity: ReconciliationEntity)
}
