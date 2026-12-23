package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.AccountEntity

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY name ASC")
    fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE status = 'ACTIVE' ORDER BY name ASC")
    fun getActive(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    fun getById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(account: AccountEntity)

    @Update
    fun update(account: AccountEntity)
}
