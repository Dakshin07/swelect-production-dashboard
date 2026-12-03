package com.example.data

import com.example.data.local.SavedShiftEntity
import com.example.data.local.SolarDao
import com.example.data.local.StationDraftEntity
import com.example.data.preferences.AppPreferences
import com.example.model.JsonBackupCodec
import com.example.model.SavedShiftEntry
import com.example.model.ShiftState
import com.example.model.Station
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.time.Instant

class SolarRepository(
    private val dao: SolarDao,
    private val prefs: AppPreferences
) {
    val isDarkThemeFlow: Flow<Boolean> = prefs.isDarkThemeFlow

    val savedShiftsFlow: Flow<List<SavedShiftEntry>> = dao.observeSavedShifts().map { entities ->
        entities.mapNotNull { entity ->
            runCatching {
                val json = JSONObject(entity.stateJson)
                val state = JsonBackupCodec.shiftStateFromJson(
                    json,
                    Station.fromDisplayName(entity.stationName)
                )
                SavedShiftEntry(
                    id = entity.id,
                    dateDmy = entity.dateDmy,
                    shift = entity.shift,
                    tag = entity.tag,
                    savedAtIso = entity.savedAtIso,
                    state = state
                )
            }.getOrNull()
        }
    }

    suspend fun getActiveStation(): Station = prefs.getActiveStation()

    suspend fun setActiveStation(station: Station) = prefs.setActiveStation(station)

    suspend fun setDarkTheme(isDark: Boolean) = prefs.setDarkTheme(isDark)

    suspend fun loadStationDraft(station: Station): ShiftState? {
        val entity = dao.getStationDraft(station.displayName) ?: return null
        return runCatching {
            JsonBackupCodec.shiftStateFromJson(JSONObject(entity.stateJson), station)
        }.getOrNull()
    }

    suspend fun saveStationDraft(state: ShiftState, hourlyDowntimes: List<Double>) {
        val json = JsonBackupCodec.shiftStateToJson(state, hourlyDowntimes).toString()
        dao.upsertStationDraft(
            StationDraftEntity(
                stationName = state.station.displayName,
                stateJson = json,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteStationDraft(station: Station) {
        dao.deleteStationDraft(station.displayName)
    }

    suspend fun archiveShift(state: ShiftState, tag: String = ""): Boolean {
        val existing = dao.getAllSavedShifts()
        val stateSig = JsonBackupCodec.signature(state)
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        val duplicateSameSig = existing.any { item ->
            val parsed = runCatching {
                JsonBackupCodec.shiftStateFromJson(JSONObject(item.stateJson), state.station)
            }.getOrNull()
            item.dateDmy == dmy &&
                item.shift == state.shift &&
                item.stationName == state.station.displayName &&
                parsed != null &&
                JsonBackupCodec.signature(parsed) == stateSig
        }
        if (duplicateSameSig) return true

        val nowIso = state.savedAtIso.ifBlank { Instant.now().toString() }
        val id = "${System.currentTimeMillis()}_${(100000..999999).random()}"
        val json = JsonBackupCodec.shiftStateToJson(state).toString()
        dao.insertSavedShift(
            SavedShiftEntity(
                id = id,
                stationName = state.station.displayName,
                dateDmy = dmy,
                shift = state.shift,
                tag = tag,
                savedAtIso = nowIso,
                stateJson = json,
                createdAtMs = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun hasUntaggedDuplicate(dateIso: String, shift: String, station: Station): Boolean {
        val dmy = JsonBackupCodec.isoToDmy(dateIso)
        return dao.getAllSavedShifts().any {
            it.dateDmy == dmy &&
                it.shift == shift &&
                it.stationName == station.displayName &&
                it.tag.isBlank()
        }
    }

    suspend fun saveExplicitShift(state: ShiftState, replaceExisting: Boolean): SavedShiftEntry {
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        if (replaceExisting) {
            dao.deleteUntaggedDuplicate(dmy, state.shift, state.station.displayName)
        }
        val nowIso = Instant.now().toString()
        val withTime = state.copy(savedAtIso = nowIso)
        val id = "${System.currentTimeMillis()}_${(100000..999999).random()}"
        val json = JsonBackupCodec.shiftStateToJson(withTime).toString()
        dao.insertSavedShift(
            SavedShiftEntity(
                id = id,
                stationName = state.station.displayName,
                dateDmy = dmy,
                shift = state.shift,
                tag = "",
                savedAtIso = nowIso,
                stateJson = json,
                createdAtMs = System.currentTimeMillis()
            )
        )
        return SavedShiftEntry(id, dmy, state.shift, "", nowIso, withTime)
    }

    suspend fun deleteSavedShift(id: String) {
        dao.deleteSavedShift(id)
    }

    suspend fun buildFullBackupJson(activeStation: Station): String {
        val draftMap = mutableMapOf<Station, ShiftState>()
        for (entity in dao.getAllStationDrafts()) {
            val stn = Station.fromDisplayName(entity.stationName)
            runCatching {
                JsonBackupCodec.shiftStateFromJson(JSONObject(entity.stateJson), stn)
            }.getOrNull()?.let { draftMap[stn] = it }
        }
        val saved = dao.getAllSavedShifts().mapNotNull { entity ->
            runCatching {
                val stn = Station.fromDisplayName(entity.stationName)
                val st = JsonBackupCodec.shiftStateFromJson(JSONObject(entity.stateJson), stn)
                SavedShiftEntry(entity.id, entity.dateDmy, entity.shift, entity.tag, entity.savedAtIso, st)
            }.getOrNull()
        }
        return JsonBackupCodec.buildFullBackupJson(activeStation, draftMap, saved)
    }

    suspend fun importFullBackupJson(raw: String): Result<Unit> = runCatching {
        val parsed = JsonBackupCodec.parseFullBackupJson(raw)
        val now = System.currentTimeMillis()
        for ((stn, state) in parsed.stationDrafts) {
            dao.upsertStationDraft(
                StationDraftEntity(
                    stationName = stn.displayName,
                    stateJson = JsonBackupCodec.shiftStateToJson(state).toString(),
                    updatedAtMs = now
                )
            )
        }
        val existingIds = dao.getAllSavedShifts().map { it.id }.toSet()
        val toInsert = parsed.savedShifts.filter { it.id !in existingIds }.mapIndexed { idx, entry ->
            SavedShiftEntity(
                id = entry.id,
                stationName = entry.state.station.displayName,
                dateDmy = entry.dateDmy,
                shift = entry.shift,
                tag = entry.tag,
                savedAtIso = entry.savedAtIso,
                stateJson = JsonBackupCodec.shiftStateToJson(entry.state).toString(),
                createdAtMs = now - idx
            )
        }
        if (toInsert.isNotEmpty()) {
            dao.insertSavedShifts(toInsert)
        }
    }
}
