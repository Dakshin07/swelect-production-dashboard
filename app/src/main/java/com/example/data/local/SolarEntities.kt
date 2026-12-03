package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "station_drafts")
data class StationDraftEntity(
    @PrimaryKey val stationName: String,
    val stateJson: String,
    val updatedAtMs: Long
)

@Entity(tableName = "saved_shifts")
data class SavedShiftEntity(
    @PrimaryKey val id: String,
    val stationName: String,
    val dateDmy: String,
    val shift: String,
    val tag: String,
    val savedAtIso: String,
    val stateJson: String,
    val createdAtMs: Long
)
