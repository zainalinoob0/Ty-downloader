package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadItemDao {
    @Query("SELECT * FROM download_items ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadItemEntity>>

    @Query("SELECT * FROM download_items ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<DownloadItemEntity>

    @Query("SELECT * FROM download_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadItemEntity): Long

    @Update
    suspend fun update(item: DownloadItemEntity)

    @Query(
        """
        UPDATE download_items
        SET status = :status,
            progress = :progress,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            speedBytesPerSec = :speedBytesPerSec,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: Long,
        status: String,
        progress: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_items
        SET status = :status,
            progress = :progress,
            localUri = :localUri,
            fileName = :fileName,
            mimeType = :mimeType,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            speedBytesPerSec = 0,
            errorMessage = NULL,
            providerUsed = COALESCE(:providerUsed, providerUsed),
            title = COALESCE(:title, title),
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun markCompleted(
        id: Long,
        status: String,
        progress: Int = 100,
        localUri: String,
        fileName: String,
        mimeType: String,
        downloadedBytes: Long,
        totalBytes: Long,
        providerUsed: String? = null,
        title: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_items
        SET status = :status,
            speedBytesPerSec = 0,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateStatus(
        id: Long,
        status: String,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_items SET providerUsed = :provider, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProviderUsed(
        id: Long,
        provider: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_items SET rotationLog = :log, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateRotationLog(
        id: Long,
        log: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_items SET serverJobId = :jobId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateServerJobId(
        id: Long,
        jobId: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM download_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM download_items")
    suspend fun deleteAll()
}
