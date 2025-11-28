package com.example.finalapp.model

import kotlinx.serialization.Serializable

@Serializable
data class SensorMessage(
    val deviceName: String,
    val uuid: String,
    val light: Float?,
    val proximity: Float?,
    val thumbnailBase64: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)
