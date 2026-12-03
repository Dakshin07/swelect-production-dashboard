package com.example.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.domain.SolarCalculator
import com.example.model.HOURS_IN_SHIFT
import com.example.model.HOUR_ORDINALS
import com.example.model.JsonBackupCodec
import com.example.model.ShiftState
import com.example.model.StationSummaryMetrics
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max

object SolarExportManager {

    private val CHART_COLORS_HEX = listOf("22D3EE", "10B981", "F59E0B", "A78BFA", "F472B6")
    private val CHART_COLORS_INT = listOf(
        Color.parseColor("#22D3EE"),
        Color.parseColor("#10B981"),
        Color.parseColor("#F59E0B"),
        Color.parseColor("#A78BFA"),
        Color.parseColor("#F472B6")
    )

    fun fileBaseName(state: ShiftState): String {
        val stClean = state.station.displayName
            .replace(Regex("""[^0-9A-Za-z]+"""), "_")
            .trim('_')
        val datePart = state.dateIso.ifBlank { "no-date" }
        val shiftPart = state.shift.ifBlank { "none" }
        return "${stClean}_Report_${datePart}_Shift-$shiftPart"
    }

    fun writeExcelToStream(
        out: OutputStream,
        state: ShiftState,
        metrics: StationSummaryMetrics
    ) {
        val c = state.station.unitCount
        val unitNames = state.station.unitNames
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso)
        val os = SolarCalculator.round2(metrics.overallDowntimeMin)

        val rows = mutableListOf<List<XCell>>()
        rows += listOf(XCell.str("${state.station.displayName.uppercase()} — PRODUCTION REPORT", 6))
        rows += listOf(
            XCell.str("Station", 1),
            XCell.str(state.station.displayName, 0),
            XCell.str("Date", 1),
            XCell.str(dmy, 0),
            XCell.str("Shift", 1),
            XCell.str(state.shift.ifBlank { "-" }, 0),
            XCell.str("Calc Downtime (min)", 1),
            XCell.num(os, 3)
        )
        rows.add(emptyList())

        val hdr = mutableListOf("Hour")
        hdr.addAll(unitNames)
        if (c > 1) hdr.add("Hourly Total")
        hdr.add("Calc DT (min)")
        rows.add(hdr.map { XCell.str(it, 2) })

        for (h in 0 until HOURS_IN_SHIFT) {
            val row = mutableListOf<XCell>()
            row += XCell.str("${HOUR_ORDINALS[h]} hr", 4)
            for (j in 0 until c) {
                row += XCell.num(metrics.moduleMatrix[j][h].toDouble(), 7)
            }
            if (c > 1) {
                row += XCell.num(metrics.hourlyTotals[h].toDouble(), 4)
            }
            row += XCell.num(SolarCalculator.round2(metrics.hourlyDowntimesMin[h]), 3)
            rows += row
        }

        val totRow = mutableListOf<XCell>()
        totRow += XCell.str("TOTAL", 4)
        for (j in 0 until c) totRow += XCell.num(metrics.unitModuleTotals[j].toDouble(), 4)
        if (c > 1) totRow += XCell.num(metrics.totalModules.toDouble(), 4)
        totRow += XCell.num(os, 5)
        rows += totRow

        val widths = mutableListOf(14)
        repeat(c) { widths += 12 }
        if (c > 1) widths += 14
        widths += 15

        val totalColIdx = if (c > 1) c + 1 else 1
        val lineChartXml = buildChartXml(
            isLine = true,
            title = "Hourly Production Trend",
            catRef = "Report!\$A\$5:\$A\$12",
            seriesList = unitNames.mapIndexed { i, nm ->
                val col = colLetter(i + 1)
                ChartSeries(
                    nameRef = "Report!\$${col}\$4",
                    valRef = "Report!\$${col}\$5:\$${col}\$12",
                    colorHex = CHART_COLORS_HEX[i % CHART_COLORS_HEX.size]
                )
            }
        )
        val totalColLetter = colLetter(totalColIdx)
        val barChartXml = buildChartXml(
            isLine = false,
            title = "Hourly Output",
            catRef = "Report!\$A\$5:\$A\$12",
            seriesList = listOf(
                ChartSeries(
                    nameRef = "Report!\$${totalColLetter}\$4",
                    valRef = "Report!\$${totalColLetter}\$5:\$${totalColLetter}\$12",
                    colorHex = "0284C7"
                )
            )
        )

        val wsXml = buildWorksheetXml(widths, rows)
        val entries = listOf(
            "[Content_Types].xml" to contentTypesXml(2),
            "_rels/.rels" to ROOT_RELS_XML,
            "xl/workbook.xml" to WORKBOOK_XML,
            "xl/_rels/workbook.xml.rels" to WORKBOOK_RELS_XML,
            "xl/styles.xml" to XL_STYLES_XML,
            "xl/worksheets/sheet1.xml" to wsXml,
            "xl/worksheets/_rels/sheet1.xml.rels" to SHEET_RELS_XML,
            "xl/drawings/drawing1.xml" to DRAWING_XML,
            "xl/drawings/_rels/drawing1.xml.rels" to DRAWING_RELS_XML,
            "xl/charts/chart1.xml" to lineChartXml,
            "xl/charts/chart2.xml" to barChartXml
        )

        ZipOutputStream(out).use { zos ->
            for ((name, text) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }

    fun writePdfToStream(
        out: OutputStream,
        state: ShiftState,
        metrics: StationSummaryMetrics
    ) {
        val pageWidth = 842
        val pageHeight = 595
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        drawPdfPage(page.canvas, pageWidth.toFloat(), pageHeight.toFloat(), state, metrics)
        pdf.finishPage(page)
        pdf.writeTo(out)
        pdf.close()
    }

    fun printReport(
        context: Context,
        state: ShiftState,
        metrics: StationSummaryMetrics
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = fileBaseName(state)
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Destination descriptor missing")
                    return
                }
                try {
                    FileOutputStream(destination.fileDescriptor).use { fos ->
                        writePdfToStream(fos, state, metrics)
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        val attrs = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
            .build()
        printManager.print(jobName, adapter, attrs)
    }

    fun shareFile(context: Context, fileName: String, mimeType: String, writeBlock: (OutputStream) -> Unit) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, fileName)
        FileOutputStream(file).use(writeBlock)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $fileName"))
    }

    fun shareText(context: Context, text: String, title: String = "Share WhatsApp Report") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    private fun drawPdfPage(
        canvas: Canvas,
        pw: Float,
        ph: Float,
        state: ShiftState,
        metrics: StationSummaryMetrics
    ) {
        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, pw, ph, bgPaint)

        val pad = 20f
        val contentW = pw - pad * 2
        val navy = Color.parseColor("#0F2942")
        val lightBlueBg = Color.parseColor("#E0F2FE")
        val slateBorder = Color.parseColor("#CBD5E1")
        val slateText = Color.parseColor("#0F172A")
        val muteText = Color.parseColor("#475569")

        // Header banner
        val hdrRect = RectF(pad, pad, pw - pad, pad + 48f)
        val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navy }
        canvas.drawRoundRect(hdrRect, 8f, 8f, hdrPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 9.5f
        }
        canvas.drawText(
            "SOLAR PRODUCTION REPORT — ${state.station.displayName.uppercase()}",
            pad + 14f,
            pad + 20f,
            titlePaint
        )
        val dmy = JsonBackupCodec.isoToDmy(state.dateIso).ifBlank { "-" }
        val sh = state.shift.ifBlank { "-" }
        canvas.drawText(
            "Station: ${state.station.displayName}   |   Date: $dmy   |   Shift: $sh",
            pad + 14f,
            pad + 36f,
            subPaint
        )

        // Header KPI pills
        val kpiBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 255, 255, 255) }
        val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BAE6FD")
            textSize = 7.5f
            textAlign = Paint.Align.RIGHT
        }
        val kpiValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val r2 = RectF(pw - pad - 110f, pad + 7f, pw - pad - 10f, pad + 41f)
        val r1 = RectF(pw - pad - 220f, pad + 7f, pw - pad - 118f, pad + 41f)
        canvas.drawRoundRect(r1, 5f, 5f, kpiBoxPaint)
        canvas.drawRoundRect(r2, 5f, 5f, kpiBoxPaint)
        canvas.drawText("TOTAL OUTPUT", r1.right - 8f, r1.top + 12f, kpiLabelPaint)
        canvas.drawText(SolarCalculator.fmtInt(metrics.totalModules), r1.right - 8f, r1.top + 27f, kpiValPaint)
        canvas.drawText("CALC DOWNTIME", r2.right - 8f, r2.top + 12f, kpiLabelPaint)
        canvas.drawText("${SolarCalculator.fmtMin(metrics.overallDowntimeMin)} min", r2.right - 8f, r2.top + 27f, kpiValPaint)

        // Middle two-column area
        val midTop = hdrRect.bottom + 12f
        val midBottom = midTop + 260f
        val leftW = contentW * 0.54f
        val rightLeft = pad + leftW + 12f
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = slateBorder
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val secHdrFill = Paint().apply { color = lightBlueBg }
        val secHdrText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navy
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Left: Hourly table
        val tableBox = RectF(pad, midTop, pad + leftW, midBottom)
        canvas.drawRect(tableBox.left, tableBox.top, tableBox.right, tableBox.top + 20f, secHdrFill)
        canvas.drawText("HOURLY PRODUCTION LOG", tableBox.left + 8f, tableBox.top + 13.5f, secHdrText)
        canvas.drawRoundRect(tableBox, 5f, 5f, borderPaint)

        val c = state.station.unitCount
        val cols = listOf("Hour") + state.station.unitNames + listOf("Total", "DT(m)")
        val colW = leftW / cols.size
        val rowH = (midBottom - midTop - 22f) / 10f
        val cellText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = slateText
            textSize = 8.5f
            textAlign = Paint.Align.CENTER
        }
        val boldCellText = Paint(cellText).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hdrRowFill = Paint().apply { color = Color.parseColor("#F1F5F9") }

        val tStart = midTop + 22f
        canvas.drawRect(tableBox.left, tStart, tableBox.right, tStart + rowH, hdrRowFill)
        cols.forEachIndexed { idx, title ->
            canvas.drawText(title, tableBox.left + colW * (idx + 0.5f), tStart + rowH * 0.68f, boldCellText)
        }
        for (h in 0 until HOURS_IN_SHIFT) {
            val y = tStart + rowH * (h + 1)
            canvas.drawLine(tableBox.left, y, tableBox.right, y, borderPaint)
            canvas.drawText("${HOUR_ORDINALS[h]} hr", tableBox.left + colW * 0.5f, y + rowH * 0.68f, boldCellText)
            for (j in 0 until c) {
                canvas.drawText(
                    metrics.moduleMatrix[j][h].toString(),
                    tableBox.left + colW * (j + 1.5f),
                    y + rowH * 0.68f,
                    cellText
                )
            }
            canvas.drawText(
                metrics.hourlyTotals[h].toString(),
                tableBox.left + colW * (c + 1.5f),
                y + rowH * 0.68f,
                boldCellText
            )
            canvas.drawText(
                SolarCalculator.fmtMin(metrics.hourlyDowntimesMin[h]),
                tableBox.left + colW * (c + 2.5f),
                y + rowH * 0.68f,
                cellText
            )
        }
        val totY = tStart + rowH * 9
        canvas.drawRect(tableBox.left, totY, tableBox.right, midBottom, secHdrFill)
        canvas.drawText("TOTAL", tableBox.left + colW * 0.5f, totY + rowH * 0.68f, boldCellText)
        for (j in 0 until c) {
            canvas.drawText(
                metrics.unitModuleTotals[j].toString(),
                tableBox.left + colW * (j + 1.5f),
                totY + rowH * 0.68f,
                boldCellText
            )
        }
        canvas.drawText(metrics.totalModules.toString(), tableBox.left + colW * (c + 1.5f), totY + rowH * 0.68f, boldCellText)
        canvas.drawText(
            SolarCalculator.fmtMin(metrics.overallDowntimeMin),
            tableBox.left + colW * (c + 2.5f),
            totY + rowH * 0.68f,
            boldCellText
        )

        // Right: WhatsApp Report Snapshot
        val waBox = RectF(rightLeft, midTop, pw - pad, midBottom)
        canvas.drawRect(waBox.left, waBox.top, waBox.right, waBox.top + 20f, secHdrFill)
        canvas.drawText("WHATSAPP REPORT SNAPSHOT", waBox.left + 8f, waBox.top + 13.5f, secHdrText)
        canvas.drawRoundRect(waBox, 5f, 5f, borderPaint)

        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = slateText
            textSize = 7.4f
            typeface = Typeface.MONOSPACE
        }
        var waY = waBox.top + 31f
        val maxLines = 24
        val lines = metrics.fullReportText.split('\n').take(maxLines)
        for (ln in lines) {
            if (waY > waBox.bottom - 6f) break
            canvas.drawText(ln.take(64), waBox.left + 8f, waY, monoPaint)
            waY += 9.4f
        }

        // Bottom charts
        val chartTop = midBottom + 12f
        val chartBottom = ph - pad
        val chW = (contentW - 12f) / 2f
        val chLeftBox = RectF(pad, chartTop, pad + chW, chartBottom)
        val chRightBox = RectF(pad + chW + 12f, chartTop, pw - pad, chartBottom)
        canvas.drawRoundRect(chLeftBox, 5f, 5f, borderPaint)
        canvas.drawRoundRect(chRightBox, 5f, 5f, borderPaint)
        canvas.drawText("HOURLY TREND", chLeftBox.left + 10f, chLeftBox.top + 15f, secHdrText)
        canvas.drawText("TOTAL HOURLY SHIFT OUTPUT", chRightBox.left + 10f, chRightBox.top + 15f, secHdrText)

        drawPdfLineChart(canvas, chLeftBox, state, metrics, muteText, slateBorder)
        drawPdfBarChart(canvas, chRightBox, metrics, muteText, slateText, slateBorder)
    }

    private fun drawPdfLineChart(
        canvas: Canvas,
        box: RectF,
        state: ShiftState,
        metrics: StationSummaryMetrics,
        muteColor: Int,
        gridColor: Int
    ) {
        val l = box.left + 34f
        val r = box.right - 14f
        val t = box.top + 26f
        val b = box.bottom - 22f
        val maxRaw = metrics.moduleMatrix.flatten().maxOrNull() ?: 0
        val yMax = max(4, (ceil(maxRaw / 4.0) * 4).toInt())

        val gridPaint = Paint().apply { color = gridColor; strokeWidth = 0.8f }
        val axPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muteColor; textSize = 7.5f }

        for (k in 0..4) {
            val y = t + (b - t) * (1f - k / 4f)
            canvas.drawLine(l, y, r, y, gridPaint)
            axPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${(yMax * k / 4)}", l - 4f, y + 3f, axPaint)
        }
        axPaint.textAlign = Paint.Align.CENTER
        for (h in 0 until HOURS_IN_SHIFT) {
            val x = l + h * (r - l) / (HOURS_IN_SHIFT - 1)
            canvas.drawText("H${h + 1}", x, b + 12f, axPaint)
        }

        for (j in 0 until state.station.unitCount) {
            val color = CHART_COLORS_INT[j % CHART_COLORS_INT.size]
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.FILL
            }
            val path = Path()
            for (h in 0 until HOURS_IN_SHIFT) {
                val x = l + h * (r - l) / (HOURS_IN_SHIFT - 1)
                val y = t + (b - t) * (1f - metrics.moduleMatrix[j][h].toFloat() / yMax)
                if (h == 0) path.moveTo(x, y) else path.lineTo(x, y)
                canvas.drawCircle(x, y, 2.5f, dotPaint)
            }
            canvas.drawPath(path, linePaint)
        }
    }

    private fun drawPdfBarChart(
        canvas: Canvas,
        box: RectF,
        metrics: StationSummaryMetrics,
        muteColor: Int,
        valColor: Int,
        gridColor: Int
    ) {
        val l = box.left + 34f
        val r = box.right - 14f
        val t = box.top + 26f
        val b = box.bottom - 22f
        val maxRaw = metrics.hourlyTotals.maxOrNull() ?: 0
        val yMax = max(4, (ceil(maxRaw / 4.0) * 4).toInt())

        val gridPaint = Paint().apply { color = gridColor; strokeWidth = 0.8f }
        val axPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muteColor; textSize = 7.5f }
        val vlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = valColor
            textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0284C7")
            style = Paint.Style.FILL
        }

        for (k in 0..4) {
            val y = t + (b - t) * (1f - k / 4f)
            canvas.drawLine(l, y, r, y, gridPaint)
            axPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${(yMax * k / 4)}", l - 4f, y + 3f, axPaint)
        }

        val slot = (r - l) / HOURS_IN_SHIFT
        val bw = minOf(28f, slot * 0.58f)
        axPaint.textAlign = Paint.Align.CENTER
        for (h in 0 until HOURS_IN_SHIFT) {
            val v = metrics.hourlyTotals[h]
            val bh = (b - t) * v / yMax.toFloat()
            val x = l + h * slot + (slot - bw) / 2f
            val y = b - bh
            canvas.drawRoundRect(RectF(x, y, x + bw, b), 3f, 3f, barPaint)
            canvas.drawText(v.toString(), x + bw / 2f, y - 3f, vlPaint)
            canvas.drawText("H${h + 1}", x + bw / 2f, b + 12f, axPaint)
        }
    }

    private data class XCell(val strVal: String?, val numVal: Double?, val style: Int) {
        companion object {
            fun str(v: String, style: Int) = XCell(v, null, style)
            fun num(v: Double, style: Int) = XCell(null, v, style)
        }
    }

    private data class ChartSeries(val nameRef: String, val valRef: String, val colorHex: String)

    private fun colLetter(idx: Int): String {
        var s = ""
        var i = idx + 1
        while (i > 0) {
            val m = (i - 1) % 26
            s = ('A' + m) + s
            i = (i - 1) / 26
        }
        return s
    }

    private fun xmlEsc(t: String): String =
        t.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun buildWorksheetXml(widths: List<Int>, rows: List<List<XCell>>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><cols>""")
        widths.forEachIndexed { idx, w ->
            sb.append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols><sheetData>")
        rows.forEachIndexed { ri, row ->
            sb.append("""<row r="${ri + 1}">""")
            row.forEachIndexed { ci, cell ->
                val ref = "${colLetter(ci)}${ri + 1}"
                val st = if (cell.style > 0) """ s="${cell.style}"""" else ""
                if (cell.numVal != null && cell.numVal.isFinite()) {
                    val vText = if (cell.numVal == cell.numVal.toLong().toDouble()) {
                        cell.numVal.toLong().toString()
                    } else {
                        cell.numVal.toString()
                    }
                    sb.append("""<c r="$ref"$st><v>$vText</v></c>""")
                } else {
                    sb.append("""<c r="$ref"$st t="inlineStr"><is><t xml:space="preserve">${xmlEsc(cell.strVal ?: "")}</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("""</sheetData><pageMargins left="0.25" right="0.25" top="0.3" bottom="0.3" header="0.1" footer="0.1"/><pageSetup orientation="landscape" paperSize="9" fitToWidth="1" fitToHeight="1"/><drawing r:id="rId1"/></worksheet>""")
        return sb.toString()
    }

    private fun buildChartXml(
        isLine: Boolean,
        title: String,
        catRef: String,
        seriesList: List<ChartSeries>
    ): String {
        val tag = if (isLine) "lineChart" else "barChart"
        val extra = if (isLine) """<c:grouping val="standard"/><c:varyColors val="0"/>""" else """<c:barDir val="col"/><c:grouping val="clustered"/><c:varyColors val="0"/>"""
        val serXml = seriesList.mapIndexed { idx, s ->
            val marker = if (isLine) """<c:marker><c:symbol val="circle"/><c:size val="5"/></c:marker>""" else ""
            val ln = if (isLine) """<a:ln w="22000"><a:solidFill><a:srgbClr val="${s.colorHex}"/></a:solidFill></a:ln>""" else ""
            """<c:ser><c:idx val="$idx"/><c:order val="$idx"/><c:tx><c:strRef><c:f>${s.nameRef}</c:f></c:strRef></c:tx><c:spPr><a:solidFill><a:srgbClr val="${s.colorHex}"/></a:solidFill>$ln</c:spPr>$marker<c:cat><c:strRef><c:f>$catRef</c:f></c:strRef></c:cat><c:val><c:numRef><c:f>${s.valRef}</c:f></c:numRef></c:val></c:ser>"""
        }.joinToString("")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><c:chart><c:title><c:tx><c:rich><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr sz="1000" b="1"/><a:t>${xmlEsc(title)}</a:t></a:r></a:p></c:rich></c:tx><c:overlay val="0"/></c:title><c:autoTitleDeleted val="0"/><c:plotArea><c:layout/><c:$tag>$extra$serXml<c:dLbls><c:showLegendKey val="0"/><c:showVal val="${if (!isLine) "1" else "0"}"/><c:showCatName val="0"/><c:showSerName val="0"/><c:showPercent val="0"/></c:dLbls><c:axId val="1111"/><c:axId val="2222"/></c:$tag><c:catAx><c:axId val="1111"/><c:scaling><c:orientation val="minMax"/></c:scaling><c:delete val="0"/><c:axPos val="b"/><c:crossAx val="2222"/></c:catAx><c:valAx><c:axId val="2222"/><c:scaling><c:orientation val="minMax"/></c:scaling><c:delete val="0"/><c:axPos val="l"/><c:majorGridlines/><c:crossAx val="1111"/></c:valAx></c:plotArea><c:legend><c:legendPos val="b"/><c:overlay val="0"/></c:legend><c:plotVisOnly val="1"/></c:chart></c:chartSpace>"""
    }

    private fun contentTypesXml(chartCount: Int): String {
        val charts = (1..chartCount).joinToString("") {
            """<Override PartName="/xl/charts/chart$it.xml" ContentType="application/vnd.openxmlformats-drawingml.chart+xml"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>$charts</Types>"""
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
    private const val WORKBOOK_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Report" sheetId="1" r:id="rId1"/></sheets></workbook>"""
    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
    private const val SHEET_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/></Relationships>"""
    private const val DRAWING_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart2.xml"/></Relationships>"""
    private const val DRAWING_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><xdr:twoCellAnchor><xdr:from><xdr:col>0</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>15</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>3</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>29</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=""><xdr:nvGraphicFramePr><xdr:cNvPr id="2" name="Chart 1"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr><xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart"><c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId1"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor><xdr:twoCellAnchor><xdr:from><xdr:col>4</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>15</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>7</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>29</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=""><xdr:nvGraphicFramePr><xdr:cNvPr id="3" name="Chart 2"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr><xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart"><c:chart xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" r:id="rId2"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor></xdr:wsDr>"""
    private const val XL_STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="2"><numFmt numFmtId="164" formatCode="0.00&quot;%&quot;"/><numFmt numFmtId="165" formatCode="&quot;₹&quot;#,##0.00"/></numFmts><fonts count="4"><font><sz val="9"/><name val="Arial"/></font><font><b/><sz val="9"/><name val="Arial"/></font><font><b/><sz val="9"/><color rgb="FFFFFFFF"/><name val="Arial"/></font><font><b/><sz val="13"/><color rgb="FF0F2942"/><name val="Arial"/></font></fonts><fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0F2942"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE0F2FE"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFCBD5E1"/></left><right style="thin"><color rgb="FFCBD5E1"/></right><top style="thin"><color rgb="FFCBD5E1"/></top><bottom style="thin"><color rgb="FFCBD5E1"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="8"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="2" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="0" fontId="1" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="2" fontId="1" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}
