package com.example.finalapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val localLight: Float?,
    val localProximity: Float?,
    val remoteDeviceName: String?,
    val remoteUUID: String?,
    val remoteLight: Float?,
    val remoteProximity: Float?,
    val imageBase64: String?
)