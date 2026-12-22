package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.ClassificationRuleEntity

@Dao
interface ClassificationRuleDao {
    @Query("SELECT * FROM classification_rules WHERE enabled = 1 ORDER BY priority DESC")
    fun getEnabledByPriority(): List<ClassificationRuleEntity>

    @Query("SELECT * FROM classification_rules ORDER BY priority DESC")
    fun getAll(): List<ClassificationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(rule: ClassificationRuleEntity)

    @Update
    fun update(rule: ClassificationRuleEntity)
}
