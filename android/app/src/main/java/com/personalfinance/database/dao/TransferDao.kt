package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.TransferEntity

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY created_at DESC")
    fun getAll(): List<TransferEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(transfer: TransferEntity)

    @Update
    fun update(transfer: TransferEntity)
}
