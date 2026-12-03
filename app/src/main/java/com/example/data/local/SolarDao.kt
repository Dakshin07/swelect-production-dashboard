package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SolarDao {
    @Query("SELECT * FROM station_drafts WHERE stationName = :stationName LIMIT 1")
    suspend fun getStationDraft(stationName: String): StationDraftEntity?

    @Query("SELECT * FROM station_drafts")
    suspend fun getAllStationDrafts(): List<StationDraftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStationDraft(draft: StationDraftEntity)

    @Query("DELETE FROM station_drafts WHERE stationName = :stationName")
    suspend fun deleteStationDraft(stationName: String)

    @Query("SELECT * FROM saved_shifts ORDER BY createdAtMs DESC")
    fun observeSavedShifts(): Flow<List<SavedShiftEntity>>

    @Query("SELECT * FROM saved_shifts ORDER BY createdAtMs DESC")
    suspend fun getAllSavedShifts(): List<SavedShiftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedShift(shift: SavedShiftEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedShifts(shifts: List<SavedShiftEntity>)

    @Query("DELETE FROM saved_shifts WHERE id = :id")
    suspend fun deleteSavedShift(id: String)

    @Query("DELETE FROM saved_shifts WHERE dateDmy = :dateDmy AND shift = :shift AND stationName = :stationName AND tag = ''")
    suspend fun deleteUntaggedDuplicate(dateDmy: String, shift: String, stationName: String)
}
