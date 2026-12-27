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

    @Query("SELECT * FROM custom_providers WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): CustomProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: CustomProviderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(providers: List<CustomProviderEntity>)

    @Update
    suspend fun update(provider: CustomProviderEntity)

    @Query("UPDATE custom_providers SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query(
        """
        UPDATE custom_providers
        SET totalSuccesses = totalSuccesses + 1,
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
        SET totalFailures = totalFailures + 1,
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
