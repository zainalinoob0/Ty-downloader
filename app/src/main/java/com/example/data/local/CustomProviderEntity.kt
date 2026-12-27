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
    // Free-tier metadata & usage tracking
    val freeTierLabel: String = "",
    val monthlyQuotaCredits: Int = 0,
    val creditsUsed: Int = 0,
    val totalRequests: Int = 0,
    val healthCheckUrl: String = "",
    val docsUrl: String = "",
    val isBuiltInDefault: Boolean = false,
    // API checker telemetry
    val lastCheckStatus: String? = null,
    val lastCheckLatencyMs: Long? = null,
    val lastCheckedAt: Long = 0L,
    // Auto-rotation health telemetry
    val totalSuccesses: Int = 0,
    val totalFailures: Int = 0,
    val consecutiveFailures: Int = 0,
    val cooldownUntil: Long = 0L,
    val lastError: String? = null,
    val lastUsedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
