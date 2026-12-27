package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomProviderDao {
    @Query("SELECT * FROM custom_providers ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<CustomProviderEntity>>

    @Query("SELECT * FROM custom_providers WHERE enabled = 1 ORDER BY priority ASC, name ASC")
    suspend fun getEnabledProviders(): List<CustomProviderEntity>

    @Query("SELECT * FROM custom_providers ORDER BY priority ASC, name ASC")
    suspend fun getAll(): List<CustomProviderEntity>

    @Query("SELECT * FROM custom_providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CustomProviderEntity?

    @Query("SELECT * FROM custom_providers WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): CustomProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: CustomProviderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(providers: List<CustomProviderEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(providers: List<CustomProviderEntity>)

    @Update
    suspend fun update(provider: CustomProviderEntity)

    @Query("UPDATE custom_providers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query(
        """
        UPDATE custom_providers
        SET apiKey = :apiKey,
            consecutiveFailures = 0,
            cooldownUntil = 0,
            lastError = NULL,
            lastCheckStatus = NULL
        WHERE id = :id
        """
    )
    suspend fun updateApiKey(id: Long, apiKey: String)

    @Query(
        """
        UPDATE custom_providers
        SET lastCheckStatus = :status,
            lastCheckLatencyMs = :latencyMs,
            lastCheckedAt = :checkedAt,
            lastError = :lastError
        WHERE id = :id
        """
    )
    suspend fun updateCheckResult(
        id: Long,
        status: String,
        latencyMs: Long,
        checkedAt: Long,
        lastError: String?
    )

    @Query(
        """
        UPDATE custom_providers
        SET totalRequests = totalRequests + 1,
            totalSuccesses = totalSuccesses + 1,
            creditsUsed = creditsUsed + 1,
            consecutiveFailures = 0,
            cooldownUntil = 0,
            lastError = NULL,
            lastUsedAt = :now
        WHERE id = :id
        """
    )
    suspend fun recordSuccess(id: Long, now: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE custom_providers
        SET totalRequests = totalRequests + 1,
            totalFailures = totalFailures + 1,
            consecutiveFailures = consecutiveFailures + 1,
            cooldownUntil = CASE WHEN consecutiveFailures + 1 >= 2 THEN :cooldownUntil ELSE cooldownUntil END,
            lastError = :error,
            lastUsedAt = :now
        WHERE id = :id
        """
    )
    suspend fun recordFailure(
        id: Long,
        error: String,
        cooldownUntil: Long,
        now: Long = System.currentTimeMillis()
    )

    @Query("UPDATE custom_providers SET creditsUsed = :creditsUsed WHERE id = :id")
    suspend fun setCreditsUsed(id: Long, creditsUsed: Int)

    @Query(
        """
        UPDATE custom_providers
        SET creditsUsed = 0,
            totalRequests = 0,
            totalSuccesses = 0,
            totalFailures = 0,
            consecutiveFailures = 0,
            cooldownUntil = 0,
            lastError = NULL
        WHERE id = :id
        """
    )
    suspend fun resetUsage(id: Long)

    @Query(
        """
        UPDATE custom_providers
        SET consecutiveFailures = 0,
            cooldownUntil = 0,
            lastError = NULL
        """
    )
    suspend fun resetAllHealth()

    @Query("DELETE FROM custom_providers WHERE id = :id")
    suspend fun deleteById(id: Long)
}
