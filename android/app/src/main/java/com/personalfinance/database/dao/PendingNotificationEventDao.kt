package com.personalfinance.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.personalfinance.database.entities.PendingNotificationEventEntity

@Dao
interface PendingNotificationEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: PendingNotificationEventEntity): Long

    @Update
    fun update(event: PendingNotificationEventEntity)

    @Query("SELECT * FROM pending_notification_events WHERE id = :id")
    fun getById(id: String): PendingNotificationEventEntity?

    @Query("SELECT * FROM pending_notification_events WHERE status = 'PENDING' ORDER BY posted_at_utc_millis DESC")
    fun getPending(): List<PendingNotificationEventEntity>

    @Query("SELECT COUNT(*) FROM pending_notification_events WHERE status = 'PENDING'")
    fun countPending(): Int

    @Query("SELECT * FROM pending_notification_events WHERE source_identifier = :sourceIdentifier AND content_hash = :contentHash LIMIT 1")
    fun getBySourceAndHash(sourceIdentifier: String, contentHash: String): PendingNotificationEventEntity?
}
