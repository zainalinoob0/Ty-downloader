package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "custom_providers",
    indices = [Index(value = ["name"], unique = true)]
)
data class CustomProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val priority: Int = 20,
    val matchPatternsJson: String = "[]",
    val apiKey: String = "",
    val keyEnv: String = "",
    val authType: String = "none",
    val authName: String = "",
    val method: String = "GET",
    val requestUrl: String,
    val paramsJson: String = "{}",
    val headersJson: String = "{}",
    val bodyJson: String = "{}",
    val extractFileUrl: String = "",
    val extractAudioUrl: String = "",
    val extractTitle: String = "",
    val extractThumbnail: String = "",
    val extractExt: String = "",
    // Auto-rotation health telemetry
    val totalSuccesses: Int = 0,
    val totalFailures: Int = 0,
    val consecutiveFailures: Int = 0,
    val cooldownUntil: Long = 0L,
    val lastError: String? = null,
    val lastUsedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
