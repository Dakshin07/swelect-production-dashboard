package com.example.domain

import com.example.model.HOURS_IN_SHIFT
import com.example.model.ShiftState
import com.example.model.Station

object SampleDataProvider {

    fun sampleForStation(station: Station): ShiftState {
        val m = MutableList(5) { MutableList(HOURS_IN_SHIFT) { "" } }
        val ng = MutableList(5) { MutableList(HOURS_IN_SHIFT) { "" } }
        val tg = MutableList(5) { "" }

        return when (station) {
            Station.STRINGER -> {
                val sampleHours = listOf(
                    listOf(24, 2, 22, 1, 25, 0),
                    listOf(26, 1, 24, 2, 24, 1),
                    listOf(25, 0, 25, 1, 26, 2),
                    listOf(24, 1, 23, 0, 25, 1)
                )
                sampleHours.forEachIndexed { h, row ->
                    m[0][h] = row[0].toString(); ng[0][h] = row[1].toString()
                    m[1][h] = row[2].toString(); ng[1][h] = row[3].toString()
                    m[2][h] = row[4].toString(); ng[2][h] = row[5].toString()
                }
                tg[0] = "28"; tg[1] = "28"; tg[2] = "28"
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    moduleInputs = m,
                    ngInputs = ng,
                    targets = tg
                )
            }

            Station.LAMINATOR -> {
                val sampleHours = listOf(
                    listOf(35, 7, 28, 28, 0),
                    listOf(35, 14, 35, 35, 0),
                    listOf(0, 0, 21, 28, 0),
                    listOf(21, 28, 35, 28, 0),
                    listOf(14, 35, 28, 35, 0),
                    listOf(0, 7, 14, 7, 0),
                    listOf(7, 0, 7, 21, 0),
                    listOf(0, 0, 28, 35, 0)
                )
                sampleHours.forEachIndexed { h, row ->
                    for (j in 0 until 5) m[j][h] = row[j].toString()
                }
                tg[0] = "35"; tg[1] = "35"; tg[2] = "35"; tg[3] = "35"; tg[4] = "0"
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    moduleInputs = m,
                    targets = tg,
                    fReason = "low input",
                    fUnload = "00no's"
                )
            }

            Station.GLASS_LOADING_1 -> {
                val vals = listOf(82, 49, 53, 126, 119, 52, 35, 83)
                vals.forEachIndexed { h, v -> m[0][h] = v.toString() }
                tg[0] = "90"
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    moduleInputs = m,
                    targets = tg,
                    fDowntime = "26.8min",
                    fReason = "Buffer Full"
                )
            }

            Station.GLASS_LOADING_2 -> {
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    fReason = "Auto strip machine vaccum issue OEM observation (low input)",
                    fDowntime = "50.minutes"
                )
            }

            Station.VISUAL_INSPECTION -> {
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    fReason = "*MES scanner sometime not scanning.\n* More modules cleaning issue\n* Jb rework modules unloading.\n* Manual fixed label\n* Barcode shift modules coming after checking unloading.\n* Low input",
                    fNextStop = "10 minutes"
                )
            }

            Station.TESTING -> {
                ShiftState(
                    station = station,
                    dateIso = "2026-11-01",
                    shift = "C",
                    fPpNo = "400000280",
                    fReason = "* auto sorting system update 15min\n* MES scanner randomly not scanning\n* all module cleaning issue"
                )
            }

            Station.AUTO_FRAMING -> {
                val vals = listOf(
                    0 to 85, 0 to 120, 0 to 120, 0 to 120,
                    0 to 100, 0 to 120, 0 to 70, 0 to 0
                )
                vals.forEachIndexed { h, (a, b) ->
                    m[0][h] = a.toString()
                    m[1][h] = b.toString()
                }
                tg[0] = "0"; tg[1] = "120"
                ShiftState(
                    station = station,
                    dateIso = "2026-12-01",
                    shift = "C",
                    moduleInputs = m,
                    targets = tg,
                    fReason = "* No input",
                    fDowntime = "24 minute"
                )
            }

            Station.FG_CREDIT -> {
                val vals = listOf(95, 110, 108, 115, 102, 112, 98, 105)
                vals.forEachIndexed { h, v -> m[0][h] = v.toString() }
                tg[0] = "110"
                ShiftState(
                    station = station,
                    dateIso = "2026-12-03",
                    shift = "A",
                    moduleInputs = m,
                    targets = tg,
                    fPpNo = "400000312",
                    fReason = "Normal FG palletizing & credit"
                )
            }
        }
    }
}
