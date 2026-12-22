package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalfinance.database.entities.BankEntity

@Dao
interface BankDao {
    @Query("SELECT * FROM banks ORDER BY name ASC")
    fun getAll(): List<BankEntity>

    @Query("SELECT * FROM banks WHERE code = :code LIMIT 1")
    fun getByCode(code: String): BankEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertAll(banks: List<BankEntity>)
}
