package com.example.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

object JsonBackupCodec {

    fun shiftStateToJson(state: ShiftState, hourlyDowntimes: List<Double> = List(HOURS_IN_SHIFT) { 0.0 }): JSONObject {
        val root = JSONObject()
        val c = state.station.unitCount
        root.put("version", 6)
        root.put("station", state.station.displayName)
        root.put("date", isoToDmy(state.dateIso))
        root.put("shift", state.shift)

        val hoursObj = JSONObject()
        for (h in 0 until HOURS_IN_SHIFT) {
            val hObj = JSONObject()
            for (j in 0 until c) {
                hObj.put("mc${j + 1}", cleanNumberOrEmpty(state.moduleInputs[j][h]))
                if (state.station == Station.STRINGER) {
                    hObj.put("ng${j + 1}", cleanNumberOrEmpty(state.ngInputs[j][h]))
                }
            }
            hoursObj.put((h + 1).toString(), hObj)
        }
        root.put("hours", hoursObj)

        val dhObj = JSONObject()
        for (h in 0 until HOURS_IN_SHIFT) {
            val item = JSONObject()
            item.put("downtime", hourlyDowntimes.getOrElse(h) { 0.0 })
            item.put("manual", !state.hourDowntimeOverrides[h].isNullOrBlank())
            dhObj.put((h + 1).toString(), item)
        }
        root.put("downtimeHours", dhObj)

        val rsObj = JSONObject()
        for (h in 0 until HOURS_IN_SHIFT) {
            val ro = JSONObject()
            for (j in 0 until c) {
                ro.put("mc${j + 1}", state.hourReasons[h][j])
            }
            rsObj.put((h + 1).toString(), ro)
        }
        root.put("downtimeReasons", rsObj)

        val srsObj = JSONObject()
        for (j in 0 until c) {
            srsObj.put("mc${j + 1}", state.shiftReasons[j])
        }
        root.put("shiftDowntimeReasons", srsObj)

        val dtObj = JSONObject()
        dtObj.put("hour", state.selectedPeriodIndex)
        val overridesArr = JSONArray()
        for (r in 0..HOURS_IN_SHIFT) {
            val rowArr = JSONArray()
            for (col in 0 until 5) {
                val v = state.actualOverrides[r][col]
                if (v == null) rowArr.put(JSONObject.NULL) else rowArr.put(cleanNumberOrEmpty(v))
            }
            overridesArr.put(rowArr)
        }
        dtObj.put("overrides", overridesArr)
        for (j in 0 until c) {
            dtObj.put("mc${j + 1}Target", cleanNumberOrEmpty(state.targets[j]))
        }
        root.put("downtime", dtObj)

        root.put("savedAt", state.savedAtIso.ifBlank { Instant.now().toString() })

        if (state.station == Station.STRINGER) {
            root.put("cellPrice", cleanNumberOrEmpty(state.cellPrice))
        }
        if (state.fReason.isNotEmpty()) root.put("fReason", state.fReason)
        if (state.fUnload.isNotEmpty()) root.put("fUnload", state.fUnload)
        if (state.fNextStop.isNotEmpty()) root.put("fNextStop", state.fNextStop)
        if (state.fDowntime.isNotEmpty()) root.put("fDowntime", state.fDowntime)
        if (state.fBuffer.isNotEmpty()) root.put("fBuffer", state.fBuffer)
        if (state.fBreak.isNotEmpty()) root.put("fBreak", state.fBreak)
        if (state.fPpNo.isNotEmpty()) root.put("fPpNo", state.fPpNo)
        if (state.fFgTotal.isNotEmpty()) root.put("fFgTotal", state.fFgTotal)
        if (state.fCuring.isNotEmpty()) root.put("fCuring", state.fCuring)
        if (state.reportId.isNotEmpty()) root.put("reportId", state.reportId)
        if (state.createdByName.isNotEmpty()) root.put("createdByName", state.createdByName)
        if (state.createdByUsername.isNotEmpty()) root.put("createdByUsername", state.createdByUsername)
        if (state.createdAtIso.isNotEmpty()) root.put("createdAtIso", state.createdAtIso)
        if (state.updatedByName.isNotEmpty()) root.put("updatedByName", state.updatedByName)
        if (state.updatedByUsername.isNotEmpty()) root.put("updatedByUsername", state.updatedByUsername)
        if (state.updatedAtIso.isNotEmpty()) root.put("updatedAtIso", state.updatedAtIso)
        if (state.editHistory.isNotEmpty()) {
            val ehArr = JSONArray()
            state.editHistory.forEach { ehArr.put(it) }
            root.put("editHistory", ehArr)
        }

        return root
    }

    fun shiftStateFromJson(obj: JSONObject, fallbackStation: Station? = null): ShiftState {
        val station = if (obj.has("station") && !obj.isNull("station")) {
            Station.fromDisplayName(obj.optString("station"))
        } else {
            fallbackStation ?: Station.STRINGER
        }
        val version = obj.optInt("version", 6)
        val off = if (version >= 4) 0 else 1
        val c = station.unitCount

        val dateIso = dmyOrIsoToIso(obj.optString("date", ""))
        val shRaw = obj.optString("shift", "")
        val shift = if (shRaw == "A" || shRaw == "B" || shRaw == "C") shRaw else ""

        val moduleInputs = MutableList(5) { MutableList(HOURS_IN_SHIFT) { "" } }
        val ngInputs = MutableList(5) { MutableList(HOURS_IN_SHIFT) { "" } }
        val hs = obj.optJSONObject("hours")
        if (hs != null) {
            for (h in 0 until HOURS_IN_SHIFT) {
                val hObj = hs.optJSONObject((h + 1).toString()) ?: continue
                for (j in 0 until c) {
                    moduleInputs[j][h] = readCleanNumString(hObj, "mc${j + 1}")
                    if (station == Station.STRINGER) {
                        ngInputs[j][h] = readCleanNumString(hObj, "ng${j + 1}")
                    }
                }
            }
        }

        val dtObj = obj.optJSONObject("downtime")
        val targets = MutableList(5) { "" }
        var selectedPeriodIndex = 0
        val actualOverrides = MutableList(HOURS_IN_SHIFT + 1) { MutableList<String?>(5) { null } }
        if (dtObj != null) {
            for (j in 0 until c) {
                targets[j] = readCleanNumString(dtObj, "mc${j + 1}Target")
            }
            val hi = dtObj.optInt("hour", 0) + off
            selectedPeriodIndex = if (hi in 0..HOURS_IN_SHIFT) hi else 0
            val ovArr = dtObj.optJSONArray("overrides")
            if (ovArr != null) {
                var r = 0
                while (r < ovArr.length() && r + off <= HOURS_IN_SHIFT) {
                    val rowArr = ovArr.optJSONArray(r)
                    if (rowArr != null) {
                        for (j in 0 until minOf(c, rowArr.length())) {
                            if (!rowArr.isNull(j)) {
                                actualOverrides[r + off][j] = readCleanArrayNumString(rowArr, j)
                            }
                        }
                    }
                    r++
                }
            }
        }

        val hourDowntimeOverrides = MutableList<String?>(HOURS_IN_SHIFT) { null }
        val dhs = obj.optJSONObject("downtimeHours")
        if (dhs != null) {
            for (h in 0 until HOURS_IN_SHIFT) {
                val q = dhs.optJSONObject((h + 1).toString()) ?: continue
                if (q.optBoolean("manual", false)) {
                    val v = readCleanNumString(q, "downtime")
                    if (v.isNotEmpty()) hourDowntimeOverrides[h] = v
                }
            }
        }

        val hourReasons = MutableList(HOURS_IN_SHIFT) { MutableList(5) { "" } }
        val rss = obj.optJSONObject("downtimeReasons")
        if (rss != null) {
            for (h in 0 until HOURS_IN_SHIFT) {
                val qr = rss.optJSONObject((h + 1).toString()) ?: continue
                for (j in 0 until c) {
                    hourReasons[h][j] = qr.optString("mc${j + 1}", "").take(80)
                }
            }
        }

        val shiftReasons = MutableList(5) { "" }
        val srss = obj.optJSONObject("shiftDowntimeReasons")
        if (srss != null) {
            for (j in 0 until c) {
                shiftReasons[j] = srss.optString("mc${j + 1}", "").take(80)
            }
        }

        return ShiftState(
            station = station,
            dateIso = dateIso,
            shift = shift,
            moduleInputs = moduleInputs,
            ngInputs = ngInputs,
            targets = targets,
            selectedPeriodIndex = selectedPeriodIndex,
            actualOverrides = actualOverrides,
            hourDowntimeOverrides = hourDowntimeOverrides,
            hourReasons = hourReasons,
            shiftReasons = shiftReasons,
            cellPrice = if (station == Station.STRINGER) readCleanNumString(obj, "cellPrice") else "",
            fReason = obj.optString("fReason", ""),
            fUnload = obj.optString("fUnload", ""),
            fNextStop = obj.optString("fNextStop", ""),
            fDowntime = obj.optString("fDowntime", ""),
            fBuffer = obj.optString("fBuffer", ""),
            fBreak = obj.optString("fBreak", ""),
            fPpNo = obj.optString("fPpNo", ""),
            fFgTotal = obj.optString("fFgTotal", ""),
            fCuring = obj.optString("fCuring", ""),
            savedAtIso = obj.optString("savedAt", ""),
            reportId = obj.optString("reportId", ""),
            createdByName = obj.optString("createdByName", ""),
            createdByUsername = obj.optString("createdByUsername", ""),
            createdAtIso = obj.optString("createdAtIso", ""),
            updatedByName = obj.optString("updatedByName", ""),
            updatedByUsername = obj.optString("updatedByUsername", ""),
            updatedAtIso = obj.optString("updatedAtIso", ""),
            editHistory = buildList {
                val eh = obj.optJSONArray("editHistory")
                if (eh != null) {
                    for (i in 0 until eh.length()) {
                        val s = eh.optString(i, "")
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
        )
    }

    fun signature(state: ShiftState): String {
        val json = shiftStateToJson(state)
        json.remove("savedAt")
        json.remove("updatedAtIso")
        json.remove("updatedByName")
        json.remove("updatedByUsername")
        json.remove("editHistory")
        return json.toString()
    }

    fun buildFullBackupJson(
        activeStation: Station,
        stationDrafts: Map<Station, ShiftState>,
        savedShifts: List<SavedShiftEntry>
    ): String {
        val root = JSONObject()
        root.put("app", "SolarAllStationsProductionReport")
        root.put("exportedAt", Instant.now().toString())
        root.put("activeStation", activeStation.displayName)

        val stationsObj = JSONObject()
        for (stn in Station.entries) {
            val draft = stationDrafts[stn]
            if (draft != null) {
                stationsObj.put(stn.displayName, shiftStateToJson(draft))
            } else {
                stationsObj.put(stn.displayName, JSONObject.NULL)
            }
        }
        root.put("stations", stationsObj)

        val histArr = JSONArray()
        for (entry in savedShifts) {
            val eObj = JSONObject()
            eObj.put("id", entry.id)
            eObj.put("date", entry.dateDmy)
            eObj.put("shift", entry.shift)
            if (entry.tag.isNotEmpty()) eObj.put("tag", entry.tag)
            eObj.put("savedAt", entry.savedAtIso)
            eObj.put("state", shiftStateToJson(entry.state))
            histArr.put(eObj)
        }
        root.put("savedShifts", histArr)
        return root.toString(2)
    }

    data class ImportedBackup(
        val stationDrafts: Map<Station, ShiftState>,
        val savedShifts: List<SavedShiftEntry>
    )

    fun parseFullBackupJson(raw: String): ImportedBackup {
        val obj = JSONObject(raw)
        val drafts = mutableMapOf<Station, ShiftState>()

        val stnsObj = obj.optJSONObject("stations")
        if (stnsObj != null) {
            for (stn in Station.entries) {
                val stJson = stnsObj.optJSONObject(stn.displayName)
                if (stJson != null) {
                    drafts[stn] = shiftStateFromJson(stJson, stn)
                }
            }
        }
        obj.optJSONObject("stringerShift")?.let {
            drafts[Station.STRINGER] = shiftStateFromJson(it, Station.STRINGER)
        }
        obj.optJSONObject("laminatorShift")?.let {
            drafts[Station.LAMINATOR] = shiftStateFromJson(it, Station.LAMINATOR)
        }

        val saved = mutableListOf<SavedShiftEntry>()
        val histArr = obj.optJSONArray("savedShifts")
        if (histArr != null) {
            for (i in 0 until histArr.length()) {
                val item = histArr.optJSONObject(i) ?: continue
                val stateObj = item.optJSONObject("state") ?: continue
                val id = item.optString("id", "").ifBlank { "${System.currentTimeMillis()}_$i" }
                val state = shiftStateFromJson(stateObj, Station.STRINGER)
                saved.add(
                    SavedShiftEntry(
                        id = id,
                        dateDmy = item.optString("date", isoToDmy(state.dateIso)),
                        shift = item.optString("shift", state.shift),
                        tag = item.optString("tag", ""),
                        savedAtIso = item.optString("savedAt", state.savedAtIso),
                        state = state
                    )
                )
            }
        }
        return ImportedBackup(drafts, saved)
    }

    private fun cleanNumberOrEmpty(raw: String): Any {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val d = trimmed.toDoubleOrNull() ?: return ""
        if (!d.isFinite() || d < 0) return ""
        return if (d == d.toLong().toDouble()) d.toLong() else d
    }

    private fun readCleanNumString(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val raw = obj.opt(key)?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val d = raw.toDoubleOrNull() ?: return ""
        if (!d.isFinite() || d < 0) return ""
        return if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
    }

    private fun readCleanArrayNumString(arr: JSONArray, index: Int): String {
        if (arr.isNull(index)) return ""
        val raw = arr.opt(index)?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val d = raw.toDoubleOrNull() ?: return ""
        if (!d.isFinite() || d < 0) return ""
        return if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
    }

    fun isoToDmy(iso: String): String {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(iso.trim()) ?: return ""
        return "${m.groupValues[3]}/${m.groupValues[2]}/${m.groupValues[1]}"
    }

    fun dmyOrIsoToIso(v: String): String {
        val t = v.trim()
        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(t)) return t
        val m = Regex("""^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$""").matchEntire(t) ?: return ""
        val dd = m.groupValues[1].padStart(2, '0')
        val mm = m.groupValues[2].padStart(2, '0')
        val yyyy = m.groupValues[3]
        return "$yyyy-$mm-$dd"
    }
}
