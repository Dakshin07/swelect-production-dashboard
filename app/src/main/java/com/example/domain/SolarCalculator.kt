package com.example.domain

import com.example.model.DowntimePeriodResult
import com.example.model.HOURS_IN_SHIFT
import com.example.model.HOUR_ORDINALS
import com.example.model.JsonBackupCodec
import com.example.model.KpiCardData
import com.example.model.KpiTone
import com.example.model.STRINGS_PER_MODULE
import com.example.model.ShiftState
import com.example.model.Station
import com.example.model.StationSummaryMetrics
import com.example.model.TrendSummary
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object SolarCalculator {

    private val enUsFormat: NumberFormat by lazy {
        NumberFormat.getNumberInstance(Locale.US)
    }

    private val inrFormat: DecimalFormat by lazy {
        val symbols = DecimalFormatSymbols(Locale("en", "IN"))
        DecimalFormat("#,##,##0.00", symbols)
    }

    fun parsePositiveInt(raw: String): Int {
        val d = raw.trim().toDoubleOrNull() ?: return 0
        return if (d.isFinite() && d > 0) floor(d).toInt() else 0
    }

    fun parseTarget(raw: String): Double {
        val d = raw.trim().toDoubleOrNull() ?: return 0.0
        return if (d.isFinite() && d > 0) d else 0.0
    }

    fun round2(v: Double): Double = (v * 100.0).roundToLong() / 100.0

    fun pad2(n: Int): String {
        val safe = n.coerceAtLeast(0)
        return if (safe < 10) "0$safe" else safe.toString()
    }

    fun fmtInt(n: Int): String = enUsFormat.format(n)

    fun fmt2(v: Double): String {
        val safe = if (v.isFinite()) v else 0.0
        return String.format(Locale.US, "%.2f", safe)
    }

    fun fmtMin(v: Double): String {
        val safe = if (v.isFinite()) round2(v) else 0.0
        return if (safe == safe.toLong().toDouble()) {
            safe.toLong().toString()
        } else {
            val s = String.format(Locale.US, "%.2f", safe)
            s.trimEnd('0').trimEnd('.')
        }
    }

    fun fmtPct(v: Double): String = "${fmt2(v)}%"

    fun fmtInr(v: Double): String {
        val safe = if (v.isFinite()) v else 0.0
        return inrFormat.format(safe)
    }

    fun hrmin(totalMin: Double): String {
        val t = round2(if (totalMin.isFinite()) totalMin else 0.0)
        val h = floor(t / 60.0).toInt()
        val mm = t - h * 60.0
        var ms = fmtMin(mm)
        if (mm < 10.0) ms = "0$ms"
        return "$h hr $ms min"
    }

    fun computeMetrics(state: ShiftState): StationSummaryMetrics {
        val s = state.station
        val c = s.unitCount

        val modMatrix = List(c) { j ->
            List(HOURS_IN_SHIFT) { h -> parsePositiveInt(state.moduleInputs[j][h]) }
        }
        val ngMatrix = List(c) { j ->
            List(HOURS_IN_SHIFT) { h ->
                if (s == Station.STRINGER) parsePositiveInt(state.ngInputs[j][h]) else 0
            }
        }
        val modEntered = List(c) { j ->
            List(HOURS_IN_SHIFT) { h -> state.moduleInputs[j][h].trim().isNotEmpty() }
        }
        val ngEntered = List(c) { j ->
            List(HOURS_IN_SHIFT) { h ->
                s == Station.STRINGER && state.ngInputs[j][h].trim().isNotEmpty()
            }
        }

        val hasAnyHour = modEntered.any { it.any { entered -> entered } }
        val hasAnyNg = ngEntered.any { it.any { entered -> entered } }

        val unitModuleTotals = modMatrix.map { it.sum() }
        val unitNgTotals = ngMatrix.map { it.sum() }
        val hourlyTotals = List(HOURS_IN_SHIFT) { h ->
            (0 until c).sumOf { j -> modMatrix[j][h] }
        }

        val totalModules = unitModuleTotals.sum()
        val totalStrings = totalModules * STRINGS_PER_MODULE
        val totalNgStrings = unitNgTotals.sum()
        val totalOkStrings = totalStrings - totalNgStrings
        val overallNgPct = if (totalStrings > 0) totalNgStrings.toDouble() / totalStrings * 100.0 else 0.0
        val overallOkPct = if (totalStrings > 0) totalOkStrings.toDouble() / totalStrings * 100.0 else 0.0

        val cp = state.cellPrice.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: 0.0
        val totalNgCost = totalNgStrings * 6.0 * cp

        val targets = List(c) { j -> parseTarget(state.targets[j]) }
        val unitTargets8Hr = targets.map { it * HOURS_IN_SHIFT }
        val totalTarget8Hr = unitTargets8Hr.sum()

        val unitAch = unitTargets8Hr.mapIndexed { i, tg ->
            if (tg > 0) unitModuleTotals[i] / tg * 100.0 else 0.0
        }
        val overallAch = if (totalTarget8Hr > 0) totalModules / totalTarget8Hr * 100.0 else 0.0

        val shiftPeriod = pCalc(state, 0, modMatrix, modEntered, targets)
        val selectedPeriod = pCalc(state, state.selectedPeriodIndex, modMatrix, modEntered, targets)
        val hourlyDowntimes = List(HOURS_IN_SHIFT) { h -> hVal(state, h, modMatrix, modEntered, targets) }
        val overallDowntimeMin = round2(hourlyDowntimes.sum())

        val anyDtConfig = shiftPeriod.anyValid || state.hourDowntimeOverrides.any { !it.isNullOrBlank() }
        val hasNegativeDt = (0 until c).any { j -> selectedPeriod.unitOk[j] && selectedPeriod.downtimeMin[j] < 0.0 } ||
            (state.selectedPeriodIndex > 0 &&
                state.hourDowntimeOverrides[state.selectedPeriodIndex - 1].isNullOrBlank() &&
                selectedPeriod.anyValid &&
                selectedPeriod.overallDowntimeMin < 0.0)

        val doneHours = (0 until HOURS_IN_SHIFT).filter { hourlyTotals[it] > 0 }
        val peakVal = hourlyTotals.maxOrNull() ?: 0
        val peakIdx = hourlyTotals.indexOf(peakVal)
        val avgHr = if (doneHours.isNotEmpty()) totalModules.toDouble() / doneHours.size else 0.0

        val dtReasons = collectDowntimeReasons(state, modMatrix, modEntered, targets)
        val fullReport = buildWhatsAppReport(
            state = state,
            modMatrix = modMatrix,
            ngMatrix = ngMatrix,
            modEntered = modEntered,
            hasAnyHour = hasAnyHour,
            unitModuleTotals = unitModuleTotals,
            unitNgTotals = unitNgTotals,
            hourlyTotals = hourlyTotals,
            totalModules = totalModules,
            shiftPeriod = shiftPeriod,
            overallDowntimeMin = overallDowntimeMin,
            dtReasons = dtReasons
        )
        val copyReport = buildCopyReport(s, fullReport)

        val kpis = buildKpis(
            state = state,
            totalModules = totalModules,
            avgHr = avgHr,
            doneCount = doneHours.size,
            peakVal = peakVal,
            peakIdx = peakIdx,
            overallDowntimeMin = overallDowntimeMin,
            totalTarget8Hr = totalTarget8Hr,
            overallAch = overallAch,
            totalNgStrings = totalNgStrings,
            overallNgPct = overallNgPct,
            totalNgCost = totalNgCost,
            unitModuleTotals = unitModuleTotals
        )

        val trend = if (doneHours.size < 2) {
            TrendSummary(
                hasEnoughData = false,
                message = if (doneHours.size == 1) {
                    "Only one hour of production so far. Trend requires two active hours."
                } else {
                    "No production data recorded yet."
                },
                direction = 0,
                delta = 0,
                latestHourNum = 0,
                latestValue = 0,
                previousHourNum = 0,
                previousValue = 0
            )
        } else {
            val a = doneHours[doneHours.lastIndex]
            val b = doneHours[doneHours.lastIndex - 1]
            val ch = hourlyTotals[a] - hourlyTotals[b]
            val dir = when {
                ch > 0 -> 1
                ch < 0 -> -1
                else -> 0
            }
            val msg = when {
                ch > 0 -> "UPWARD TREND (+$ch)"
                ch < 0 -> "DOWNWARD TREND ($ch)"
                else -> "STABLE TREND (0)"
            }
            TrendSummary(
                hasEnoughData = true,
                message = msg,
                direction = dir,
                delta = ch,
                latestHourNum = a + 1,
                latestValue = hourlyTotals[a],
                previousHourNum = b + 1,
                previousValue = hourlyTotals[b]
            )
        }

        return StationSummaryMetrics(
            unitModuleTotals = unitModuleTotals,
            unitNgTotals = unitNgTotals,
            hourlyTotals = hourlyTotals,
            totalModules = totalModules,
            totalStrings = totalStrings,
            totalNgStrings = totalNgStrings,
            totalOkStrings = totalOkStrings,
            overallNgPercent = overallNgPct,
            overallOkPercent = overallOkPct,
            cellPriceValue = cp,
            totalNgCellCost = totalNgCost,
            unitTargets8Hr = unitTargets8Hr,
            totalTarget8Hr = totalTarget8Hr,
            unitAchievementPct = unitAch,
            overallAchievementPct = overallAch,
            overallDowntimeMin = overallDowntimeMin,
            shiftPeriodResult = shiftPeriod,
            selectedPeriodResult = selectedPeriod,
            hourlyDowntimesMin = hourlyDowntimes,
            anyDowntimeConfigured = anyDtConfig,
            hasAnyNegativeDowntime = hasNegativeDt,
            hasAnyHour = hasAnyHour,
            hasAnyNg = hasAnyNg,
            ngMatrix = ngMatrix,
            moduleMatrix = modMatrix,
            moduleEntered = modEntered,
            kpis = kpis,
            trend = trend,
            fullReportText = fullReport,
            copyReportText = copyReport
        )
    }

    private fun pCalc(
        state: ShiftState,
        idx: Int,
        modMatrix: List<List<Int>>,
        modEntered: List<List<Boolean>>,
        targets: List<Double>
    ): DowntimePeriodResult {
        val c = state.station.unitCount
        val hrs = if (idx == 0) (0 until HOURS_IN_SHIFT).toList() else listOf(idx - 1)
        val actuals = MutableList(c) { 0.0 }
        val counts = MutableList(c) { 0 }
        val ok = MutableList(c) { false }
        val cy = MutableList(c) { 0.0 }
        val pr = MutableList(c) { 0.0 }
        val dm = MutableList(c) { 0.0 }
        var ovrAny = false

        for (j in 0 until c) {
            var sum = hrs.sumOf { h -> modMatrix[j][h] }.toDouble()
            var cnt = hrs.count { h -> modEntered[j][h] }
            val o = state.actualOverrides[idx][j]
            if (o != null) {
                val parsed = o.trim().toDoubleOrNull()
                sum = if (parsed != null && parsed >= 0.0) parsed else 0.0
                cnt = maxOf(cnt, 1)
                ovrAny = true
            }
            actuals[j] = sum
            counts[j] = cnt
            ok[j] = targets[j] > 0.0 && cnt > 0
            cy[j] = if (targets[j] > 0.0) 3600.0 / targets[j] else 0.0
            pr[j] = cy[j] * sum
            dm[j] = if (ok[j]) (3600.0 * cnt - pr[j]) / 60.0 else 0.0
        }

        var no = hrs.count { h -> (0 until c).any { j -> modEntered[j][h] } }
        if (ovrAny) no = maxOf(no, 1)
        val oT = targets.sum()
        val oA = actuals.sum()
        val oc = if (oT > 0.0) 3600.0 / oT else 0.0
        val op = oc * oA
        val any = oT > 0.0 && no > 0
        val odt = if (any) (3600.0 * no - op) / 60.0 else 0.0

        return DowntimePeriodResult(
            targets = targets,
            actuals = actuals,
            activeHoursPerUnit = counts,
            cycleTimesSec = cy,
            prodTimesSec = pr,
            downtimeMin = dm,
            unitOk = ok,
            overallTarget = oT,
            overallActual = oA,
            activeHoursAny = no,
            overallCycleSec = oc,
            overallProdSec = op,
            anyValid = any,
            overallDowntimeMin = odt
        )
    }

    private fun hVal(
        state: ShiftState,
        h: Int,
        modMatrix: List<List<Int>>,
        modEntered: List<List<Boolean>>,
        targets: List<Double>
    ): Double {
        val o = state.hourDowntimeOverrides[h]
        if (!o.isNullOrBlank()) {
            val v = o.trim().toDoubleOrNull()
            if (v != null && v.isFinite()) return v
        }
        val p = pCalc(state, h + 1, modMatrix, modEntered, targets)
        return if (p.anyValid) round2(p.overallDowntimeMin) else 0.0
    }

    private fun isHourUsed(state: ShiftState, h: Int): Boolean {
        val s = state.station
        val c = s.unitCount
        for (j in 0 until c) {
            if (state.moduleInputs[j][h].trim().isNotEmpty()) return true
            if (s == Station.STRINGER && state.ngInputs[j][h].trim().isNotEmpty()) return true
            if (!state.actualOverrides[h + 1][j].isNullOrBlank()) return true
        }
        return !state.hourDowntimeOverrides[h].isNullOrBlank()
    }

    private fun collectDowntimeReasons(
        state: ShiftState,
        modMatrix: List<List<Int>>,
        modEntered: List<List<Boolean>>,
        targets: List<Double>
    ): List<String> {
        val c = state.station.unitCount
        val names = state.station.unitNames
        val sh = state.shift.trim()
        val items = mutableListOf<String>()

        for (h in 0 until HOURS_IN_SHIFT) {
            val p = pCalc(state, h + 1, modMatrix, modEntered, targets)
            for (j in 0 until c) {
                val r = state.hourReasons[h][j].trim()
                val m = p.downtimeMin[j].roundToInt()
                if (r.isNotEmpty()) {
                    val dtTxt = if (p.unitOk[j] && m > 0) " ${m}mins" else ""
                    val shiftSuffix = if (sh.isNotEmpty()) " (${j + 1}$sh)" else ""
                    items.add("${HOUR_ORDINALS[h]} hr - ${names[j]}$shiftSuffix: $r$dtTxt")
                }
            }
        }
        val p0 = pCalc(state, 0, modMatrix, modEntered, targets)
        for (j in 0 until c) {
            val sr = state.shiftReasons[j].trim()
            val sm = p0.downtimeMin[j].roundToInt()
            if (sr.isNotEmpty()) {
                val dtTxt = if (p0.unitOk[j] && sm > 0) " ${sm}mins" else ""
                val shiftSuffix = if (sh.isNotEmpty()) " (${j + 1}$sh)" else ""
                items.add("Shift - ${names[j]}$shiftSuffix: $sr$dtTxt")
            }
        }
        return items
    }

    private fun mergeReasonLines(manualText: String, dtReasons: List<String>): String {
        val base = manualText.trim()
        if (dtReasons.isEmpty()) return base
        val extra = dtReasons.joinToString("\n")
        return if (base.isNotEmpty()) "$base\n$extra" else extra
    }

    private fun buildWhatsAppReport(
        state: ShiftState,
        modMatrix: List<List<Int>>,
        ngMatrix: List<List<Int>>,
        modEntered: List<List<Boolean>>,
        hasAnyHour: Boolean,
        unitModuleTotals: List<Int>,
        unitNgTotals: List<Int>,
        hourlyTotals: List<Int>,
        totalModules: Int,
        shiftPeriod: DowntimePeriodResult,
        overallDowntimeMin: Double,
        dtReasons: List<String>
    ): String {
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        val sh = state.shift.ifBlank { "-" }
        return when (state.station) {
            Station.STRINGER -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    if (isHourUsed(state, h)) {
                        val ms = (0 until 3).map { j -> modMatrix[j][h] }
                        val ngs = (0 until 3).mapIndexed { j, _ ->
                            val sj = modMatrix[j][h] * STRINGS_PER_MODULE
                            val nj = ngMatrix[j][h]
                            val p = if (sj > 0) nj.toDouble() / sj * 100.0 else 0.0
                            "$nj(${fmtPct(p)})"
                        }
                        "${HOUR_ORDINALS[h]} hr : *${ms.joinToString(" / ")} = ${hourlyTotals[h]}*\nNG Str : ${ngs.joinToString(" / ")}"
                    } else {
                        "${HOUR_ORDINALS[h]} hr :\nNG Str :"
                    }
                }
                val totalNg = unitNgTotals.sum()
                val rBlock = if (dtReasons.isNotEmpty()) "\n\nReason\n${dtReasons.joinToString("\n")}" else "\n\nReason"
                "*Station : ${state.station.displayName}*\n" +
                    "*Date : $dmy*\n" +
                    "*Shift : $sh*\n\n" +
                    "*Hourly production report*\nM/C : 01 / 02 / 03\n\n" +
                    lines.joinToString("\n\n") +
                    "\n\n*M/C Total : ${unitModuleTotals.joinToString(" / ")}*\n" +
                    "*Total = $totalModules modules*\n\n" +
                    "*Total NG Str : ${unitNgTotals.joinToString(" / ")} = $totalNg*\n\n" +
                    "*Downtime (min) : ${shiftPeriod.downtimeMin.take(3).joinToString(" / ") { fmtMin(it) }}*\n" +
                    "*Overall Downtime : ${fmtMin(overallDowntimeMin)} min (${hrmin(overallDowntimeMin)})*" +
                    rBlock
            }

            Station.LAMINATOR -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val vals = (0 until 5).joinToString("/") { j -> pad2(modMatrix[j][h]) }
                    val prefix = if (h == 1) "2nd hr:" else "${HOUR_ORDINALS[h]} hr :"
                    "$prefix$vals/=${hourlyTotals[h]}"
                }
                val rsnFull = mergeReasonLines(state.fReason, dtReasons)
                val rawUnl = state.fUnload.trim()
                val unl = when {
                    rawUnl.isEmpty() -> "00no's"
                    Regex("""^\d+$""").matches(rawUnl) -> "${pad2(rawUnl.toIntOrNull() ?: 0)}no's"
                    else -> rawUnl
                }
                val calcDt = "${fmtMin(overallDowntimeMin)} min"
                val nextStop = state.fNextStop.trim()
                "*Station : Laminator*\n" +
                    "Date :$dmy\n" +
                    "Shift : $sh\n" +
                    " *Production* \n" +
                    " *Lam  : 1 / 2 / 3 / 4/ 5\n" +
                    lines.joinToString("\n") + "\n" +
                    "Total  :$totalModules\n" +
                    "Reason : $rsnFull\n" +
                    "Unloading module:$unl\n" +
                    "Down time:$calcDt\n" +
                    "Next stage stop :" + if (nextStop.isNotEmpty()) " $nextStop" else ""
            }

            Station.GLASS_LOADING_1 -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val has = modEntered[0][h]
                    val raw = state.moduleInputs[0][h].trim()
                    ("${HOUR_ORDINALS[h]} Hour\t${if (has) raw else ""}").trim()
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                "PRODUCTION HOURLY REPORT\n\n" +
                    "Station: 1 – Glass Loading\n" +
                    "Date: $dmy\n" +
                    "Shift: $sh\n\n" +
                    "Hourly Production Details\n\n" +
                    "Hour\tProduction Qty\n" +
                    lines.joinToString("\n") + "\n\n" +
                    "* Total Output: ${if (hasAnyHour) totalModules else ""}\n" +
                    "* Downtime: ${state.fDowntime.trim()}\n" +
                    "* Reason for Downtime: $rsnField"
            }

            Station.GLASS_LOADING_2 -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val has = modEntered[0][h]
                    "${HOUR_ORDINALS[h]} hr :${if (has) state.moduleInputs[0][h].trim() else ""}"
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                "**Station : 2nd Glass loading \n" +
                    "*Date :$dmy*\n" +
                    "  *Shift :$sh\n" +
                    " *Production* \n" +
                    lines.joinToString("\n") + "\n" +
                    "  Total :${if (hasAnyHour) totalModules else ""}\n" +
                    "Reason : $rsnField\n" +
                    "Downtime :${state.fDowntime.trim()}\n" +
                    "Next stage stops: ${state.fNextStop.trim()}\n" +
                    "Output Buffer:${state.fBuffer.trim()}"
            }

            Station.VISUAL_INSPECTION -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val has = modEntered[0][h]
                    ("${HOUR_ORDINALS[h]} hr : ${if (has) state.moduleInputs[0][h].trim() else ""}").trim()
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                "*Station : 360\u2070 Visual    inspection* \n" +
                    "*Date : $dmy*\n" +
                    " *Shift : $sh\n\n" +
                    "Hourly  : * Production\n\n" +
                    lines.joinToString("\n") + "\n" +
                    "Total = ${if (hasAnyHour) totalModules else ""}\n" +
                    "Reason :\n$rsnField\n\n" +
                    "Dwntime: ${state.fDowntime.trim()}\n" +
                    "Next stage stops: ${state.fNextStop.trim()}\n" +
                    "Break: ${state.fBreak.trim()}\n" +
                    "Buffer: ${state.fBuffer.trim()}"
            }

            Station.TESTING -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val has = modEntered[0][h]
                    "${HOUR_ORDINALS[h]} hr :${if (has) state.moduleInputs[0][h].trim() else ""}"
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                "*Station : Testing*\n" +
                    "_*Date : $dmy*_\n" +
                    "*Shift : $sh*\n" +
                    "*PP.NO.  ${state.fPpNo.trim()}*\n" +
                    " *Hourly : production*\n" +
                    lines.joinToString("\n") + "\n" +
                    "*Total = ${if (hasAnyHour) totalModules else ""}*\n" +
                    "*FG total = ${state.fFgTotal.trim()}*\n" +
                    "Reason t\n$rsnField\n" +
                    "*Next stage stops : ${state.fNextStop.trim()}*\n" +
                    "*Curing inside: ${state.fCuring.trim()}*"
            }

            Station.AUTO_FRAMING -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val r1 = state.moduleInputs[0][h].trim().ifEmpty { "00" }
                    val r2 = state.moduleInputs[1][h].trim().ifEmpty { "00" }
                    "${HOUR_ORDINALS[h]} hr :$r1/ $r2"
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                "*Station: Auto framing*\n" +
                    "*Date     : $dmy*\n" +
                    "*Shift   :  $sh*\n" +
                    "*Hourly production report*\n" +
                    "      M/C: 01 / 02\n" +
                    lines.joinToString("\n") + "\n" +
                    "*Total* = ${if (hasAnyHour) totalModules else ""}\n\n" +
                    "Reason :\n$rsnField\n" +
                    "Downtime:   ${state.fDowntime.trim()}\n" +
                    "Next stagestop: ${state.fNextStop.trim()}"
            }

            Station.FG_CREDIT -> {
                val lines = (0 until HOURS_IN_SHIFT).map { h ->
                    val has = modEntered[0][h]
                    ("${HOUR_ORDINALS[h]} hr : ${if (has) state.moduleInputs[0][h].trim() else ""}").trim()
                }
                val rsnField = mergeReasonLines(state.fReason, dtReasons)
                buildString {
                    append("*Station : FG CREDIT*\n")
                    append("*Date : $dmy*\n")
                    append("*Shift : $sh*\n")
                    append("*PP No : ${state.fPpNo.trim()}*\n")
                    append("*FG Credit Production Report*\n")
                    append(lines.joinToString("\n")).append("\n")
                    append("*Total FG Credit = ${if (hasAnyHour) totalModules else ""}*")
                    if (rsnField.isNotEmpty()) append("\nReason :\n$rsnField")
                    if (state.fDowntime.trim().isNotEmpty()) append("\nDowntime : ${state.fDowntime.trim()}")
                    if (state.fNextStop.trim().isNotEmpty()) append("\nNext stage stop : ${state.fNextStop.trim()}")
                }
            }
        }
    }

    private fun buildCopyReport(station: Station, fullReport: String): String {
        if (station != Station.STRINGER) return fullReport
        return fullReport
            .replace(Regex("""\n\n\*Total NG Str : [^\n]*"""), "")
            .replace(Regex("""\n\n\*Downtime \(min\) : [^\n]*\n\*Overall Downtime : [^\n]*"""), "")
    }

    private fun buildKpis(
        state: ShiftState,
        totalModules: Int,
        avgHr: Double,
        doneCount: Int,
        peakVal: Int,
        peakIdx: Int,
        overallDowntimeMin: Double,
        totalTarget8Hr: Double,
        overallAch: Double,
        totalNgStrings: Int,
        overallNgPct: Double,
        totalNgCost: Double,
        unitModuleTotals: List<Int>
    ): List<KpiCardData> {
        val list = mutableListOf(
            KpiCardData(
                label = "TOTAL OUTPUT",
                value = fmtInt(totalModules),
                subtext = if (state.station == Station.GLASS_LOADING_1) "PRODUCTION QTY" else "MODULES",
                tone = KpiTone.ACCENT
            ),
            KpiCardData(
                label = "HOURLY AVERAGE",
                value = fmt2(avgHr),
                subtext = "$doneCount ACTIVE HRS",
                tone = KpiTone.OK
            ),
            KpiCardData(
                label = "PEAK HOUR",
                value = if (peakVal > 0) fmtInt(peakVal) else "0",
                subtext = if (peakVal > 0) "AT HOUR ${peakIdx + 1}" else "NO DATA",
                tone = KpiTone.WARN
            ),
            KpiCardData(
                label = "OVERALL DOWNTIME",
                value = "${fmtMin(overallDowntimeMin)}m",
                subtext = if (totalTarget8Hr > 0) "ACH: ${fmtPct(overallAch)}" else hrmin(overallDowntimeMin).uppercase(),
                tone = KpiTone.DANGER
            )
        )

        when (state.station) {
            Station.STRINGER -> {
                list += KpiCardData("TOTAL NG STRINGS", fmtInt(totalNgStrings), "STRINGS", KpiTone.DANGER)
                list += KpiCardData("OVERALL NG %", fmtPct(overallNgPct), "OF TOTAL STRINGS", KpiTone.ACCENT)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    fmtPct(overallAch),
                    "${fmtInt(totalModules)} / ${fmtInt(totalTarget8Hr.roundToInt())}",
                    KpiTone.OK
                )
                list += KpiCardData("NG CELL COST", "₹${fmtInr(totalNgCost)}", "6 CELLS × PRICE", KpiTone.WARN)
            }
            Station.TESTING -> {
                list += KpiCardData("PP.NO.", state.fPpNo.trim().ifEmpty { "–" }, "PRODUCTION ORDER", KpiTone.ACCENT)
                list += KpiCardData("FG TOTAL", state.fFgTotal.trim().ifEmpty { "–" }, "FINISHED GOODS", KpiTone.OK)
                list += KpiCardData("CURING INSIDE", state.fCuring.trim().ifEmpty { "–" }, "CURING STATUS", KpiTone.WARN)
                list += KpiCardData("NEXT STAGE STOP", state.fNextStop.trim().ifEmpty { "–" }, "STOPPAGE NOTE", KpiTone.ACCENT)
            }
            Station.GLASS_LOADING_1 -> {
                list += KpiCardData("REPORT DOWNTIME", state.fDowntime.trim().ifEmpty { "–" }, "ENTERED NOTE", KpiTone.WARN)
                list += KpiCardData("DOWNTIME REASON", state.fReason.trim().ifEmpty { "–" }, "PRIMARY CAUSE", KpiTone.DANGER)
                list += KpiCardData("ACTIVE HOURS", "$doneCount / 8", "COMPLETED SLOTS", KpiTone.OK)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    if (totalTarget8Hr > 0) fmtPct(overallAch) else "–",
                    if (totalTarget8Hr > 0) "VS TARGET" else "SET TARGET IN DOWNTIME",
                    KpiTone.ACCENT
                )
            }
            Station.GLASS_LOADING_2 -> {
                list += KpiCardData("REPORT DOWNTIME", state.fDowntime.trim().ifEmpty { "–" }, "ENTERED NOTE", KpiTone.WARN)
                list += KpiCardData("OUTPUT BUFFER", state.fBuffer.trim().ifEmpty { "–" }, "BUFFER STATUS", KpiTone.OK)
                list += KpiCardData("NEXT STAGE STOP", state.fNextStop.trim().ifEmpty { "–" }, "STOPPAGE NOTE", KpiTone.ACCENT)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    if (totalTarget8Hr > 0) fmtPct(overallAch) else "–",
                    if (totalTarget8Hr > 0) "VS TARGET" else "SET TARGET IN DOWNTIME",
                    KpiTone.ACCENT
                )
            }
            Station.VISUAL_INSPECTION -> {
                list += KpiCardData("DOWNTIME", state.fDowntime.trim().ifEmpty { "–" }, "INSPECTION DT", KpiTone.WARN)
                list += KpiCardData("BREAK", state.fBreak.trim().ifEmpty { "–" }, "SHIFT BREAK", KpiTone.ACCENT)
                list += KpiCardData("BUFFER", state.fBuffer.trim().ifEmpty { "–" }, "BUFFER LEVEL", KpiTone.OK)
                list += KpiCardData("NEXT STAGE STOP", state.fNextStop.trim().ifEmpty { "–" }, "STOPPAGE NOTE", KpiTone.ACCENT)
            }
            Station.LAMINATOR -> {
                list += KpiCardData("UNLOADING MODULE", state.fUnload.trim().ifEmpty { "00no's" }, "UNLOADED COUNT", KpiTone.OK)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    if (totalTarget8Hr > 0) fmtPct(overallAch) else "–",
                    if (totalTarget8Hr > 0) "VS TARGET" else "SET TARGET IN DOWNTIME",
                    KpiTone.ACCENT
                )
                list += KpiCardData("NEXT STAGE STOP", state.fNextStop.trim().ifEmpty { "–" }, "STOPPAGE NOTE", KpiTone.WARN)
                list += KpiCardData("SHIFT REASON", state.fReason.trim().ifEmpty { "–" }, "PRIMARY REASON", KpiTone.ACCENT)
            }
            Station.AUTO_FRAMING -> {
                list += KpiCardData("M/C: 01 OUTPUT", fmtInt(unitModuleTotals.getOrElse(0) { 0 }), "FRAMING M/C 01", KpiTone.ACCENT)
                list += KpiCardData("M/C: 02 OUTPUT", fmtInt(unitModuleTotals.getOrElse(1) { 0 }), "FRAMING M/C 02", KpiTone.OK)
                list += KpiCardData("DOWNTIME", state.fDowntime.trim().ifEmpty { "–" }, "ENTERED NOTE", KpiTone.WARN)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    if (totalTarget8Hr > 0) fmtPct(overallAch) else "–",
                    if (totalTarget8Hr > 0) "VS TARGET" else "SET TARGET IN DOWNTIME",
                    KpiTone.ACCENT
                )
            }
            Station.FG_CREDIT -> {
                list += KpiCardData("PP NO", state.fPpNo.trim().ifEmpty { "–" }, "PRODUCTION ORDER", KpiTone.ACCENT)
                list += KpiCardData("FG CREDIT TOTAL", fmtInt(totalModules), "CREDITED MODULES", KpiTone.OK)
                list += KpiCardData("ACTIVE HOURS", "$doneCount / 8", "REPORTED HOURS", KpiTone.WARN)
                list += KpiCardData(
                    "TARGET ACHIEVEMENT",
                    if (totalTarget8Hr > 0) fmtPct(overallAch) else "–",
                    if (totalTarget8Hr > 0) "VS TARGET" else "SET TARGET IN DOWNTIME",
                    KpiTone.ACCENT
                )
            }
        }
        return list
    }
}
