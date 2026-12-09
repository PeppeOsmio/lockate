package com.peppeosmio.lockate.data.anonymous_group.remote

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

@Serializable
data class EncryptedLocationRecordDto(
    val encryptedCoordinates: EncryptedDataDto,
    val encryptedActivity: EncryptedDataDto,
    val encryptedBattery: EncryptedDataDto? = null,
    val timestamp: LocalDateTime,
)
