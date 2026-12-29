package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "calc_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expression: String,
    val formattedResult: String,
    val exactRawResult: String,
    val unitLabel: String,
    val presetSnapshot: String,
    val stepsSummary: String,
    val workspaceTag: String = "主计算器",
    val isFavorite: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_units")
data class CustomUnitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val symbol: String,
    val nameZh: String,
    val dimensionKey: String,
    val factorStr: String,
    val isGameScale: Boolean = false,
    val sourceNote: String = "用户自定义",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "offline_fx_rates")
data class OfflineFxRateEntity(
    @PrimaryKey val code: String,
    val nameZh: String,
    val midRateToCny: String,
    val buyRateToCny: String,
    val sellRateToCny: String,
    val sourceLabel: String,
    val timestampLabel: String,
)
