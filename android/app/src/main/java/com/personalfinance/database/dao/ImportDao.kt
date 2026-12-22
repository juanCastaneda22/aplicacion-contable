package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personalfinance.database.entities.ImportEntity

@Dao
interface ImportDao {
    @Query("SELECT * FROM imports ORDER BY created_at DESC")
    fun getAll(): List<ImportEntity>

    @Query("SELECT * FROM imports WHERE file_hash_sha256 = :hash LIMIT 1")
    fun findByHash(hash: String): ImportEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entity: ImportEntity)
}
