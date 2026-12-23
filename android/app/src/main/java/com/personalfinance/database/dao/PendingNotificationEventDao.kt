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

    @Query("SELECT * FROM pending_notification_events ORDER BY posted_at_utc_millis DESC")
    fun getAll(): List<PendingNotificationEventEntity>

    @Query("SELECT * FROM pending_notification_events WHERE id = :id")
    fun getById(id: String): PendingNotificationEventEntity?

    @Query("SELECT * FROM pending_notification_events WHERE status = 'PENDING' ORDER BY posted_at_utc_millis DESC")
    fun getPending(): List<PendingNotificationEventEntity>

    @Query(
        """
        SELECT * FROM pending_notification_events
        WHERE status = 'PENDING'
          AND bank_code = :bankCode
          AND detected_amount_minor = :amountMinor
          AND (
            (:reference IS NOT NULL AND :reference != '' AND LOWER(reference) = LOWER(:reference))
            OR posted_at_utc_millis BETWEEN :fromUtcMillis AND :toUtcMillis
          )
        ORDER BY posted_at_utc_millis DESC
        """,
    )
    fun findPendingDuplicates(
        bankCode: String,
        amountMinor: Long,
        fromUtcMillis: Long,
        toUtcMillis: Long,
        reference: String?,
    ): List<PendingNotificationEventEntity>

    @Query("SELECT COUNT(*) FROM pending_notification_events WHERE status = 'PENDING'")
    fun countPending(): Int

    @Query("SELECT * FROM pending_notification_events WHERE source_identifier = :sourceIdentifier AND content_hash = :contentHash LIMIT 1")
    fun getBySourceAndHash(sourceIdentifier: String, contentHash: String): PendingNotificationEventEntity?
}
