package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "download_items")
data class DownloadItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val canonicalUrl: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val linkType: String,
    val format: String,
    val quality: String,
    val includeSubtitles: Boolean,
    val embedThumbnail: Boolean,
    val numberPlaylist: Boolean,
    val status: String,
    val progress: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val localUri: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val generatedCommand: String = "",
    val errorMessage: String? = null,
    val serverJobId: String? = null,
    val providerUsed: String? = null,
    val rotationLog: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
