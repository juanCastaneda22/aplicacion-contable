package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalfinance.database.entities.SettingEntity

@Dao
interface SettingDao {
    @Query("SELECT * FROM settings ORDER BY `key` ASC")
    fun getAll(): List<SettingEntity>

    @Query("SELECT * FROM settings WHERE `key` = :key LIMIT 1")
    fun getByKey(key: String): SettingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(setting: SettingEntity)
}
