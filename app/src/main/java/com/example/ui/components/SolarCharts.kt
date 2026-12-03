package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSolarPalette
import kotlin.math.ceil
import kotlin.math.max

data class ChartSeriesData(
    val name: String,
    val color: Color,
    val values: List<Int>
)

@Composable
fun SectionBox(
    title: String,
    subtitle: String? = null,
    headerAction: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalSolarPalette.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = palette.card),
        border = BorderStroke(1.dp, palette.line),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(palette.headStart, palette.headMid, palette.headEnd)
                        )
                    )
                    .padding(horizontal = 15.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }
                if (headerAction != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    headerAction()
                }
            }
            Column(modifier = Modifier.padding(14.dp)) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartLegend(items: List<Pair<String, Color>>) {
    val palette = LocalSolarPalette.current
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mute
                )
            }
        }
    }
}

@Composable
fun EmptyChartNotice(message: String = "No production data recorded yet") {
    val palette = LocalSolarPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card2)
            .border(1.dp, palette.line, RoundedCornerShape(10.dp))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.mute
        )
    }
}

private fun niceYMax(allValues: List<Int>): Int {
    val mx = allValues.maxOrNull() ?: 0
    return max(4, (ceil(mx / 4.0) * 4).toInt())
}

@Composable
fun MultiLineChart(
    labels: List<String>,
    series: List<ChartSeriesData>,
    modifier: Modifier = Modifier
) {
    val palette = LocalSolarPalette.current
    val textMeasurer = rememberTextMeasurer()
    val yMax = niceYMax(series.flatMap { it.values })

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 14.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        drawGridAndAxes(
            textMeasurer = textMeasurer,
            leftPad = leftPad,
            rightPad = rightPad,
            topPad = topPad,
            plotW = plotW,
            plotH = plotH,
            yMax = yMax,
            gridColor = palette.line,
            labelColor = palette.mute
        )

        val n = labels.size.coerceAtLeast(2)
        labels.forEachIndexed { i, lbl ->
            val x = leftPad + i * plotW / (n - 1)
            val measured = textMeasurer.measure(
                lbl,
                TextStyle(fontSize = 10.sp, color = palette.mute)
            )
            drawText(
                measured,
                topLeft = Offset(x - measured.size.width / 2f, topPad + plotH + 6.dp.toPx())
            )
        }

        series.forEach { s ->
            val path = Path()
            s.values.forEachIndexed { i, v ->
                val x = leftPad + i * plotW / (n - 1)
                val y = topPad + plotH * (1f - v.toFloat() / yMax)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = s.color,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            s.values.forEachIndexed { i, v ->
                val x = leftPad + i * plotW / (n - 1)
                val y = topPad + plotH * (1f - v.toFloat() / yMax)
                drawCircle(color = s.color, radius = 3.6.dp.toPx(), center = Offset(x, y))
            }
        }
    }
}

@Composable
fun SimpleBarChart(
    labels: List<String>,
    values: List<Int>,
    colors: List<Color>,
    modifier: Modifier = Modifier
) {
    val palette = LocalSolarPalette.current
    val textMeasurer = rememberTextMeasurer()
    val yMax = niceYMax(values)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 20.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        drawGridAndAxes(
            textMeasurer = textMeasurer,
            leftPad = leftPad,
            rightPad = rightPad,
            topPad = topPad,
            plotW = plotW,
            plotH = plotH,
            yMax = yMax,
            gridColor = palette.line,
            labelColor = palette.mute
        )

        val n = labels.size.coerceAtLeast(1)
        val slot = plotW / n
        val bw = minOf(38.dp.toPx(), slot * 0.58f)

        values.forEachIndexed { i, v ->
            val bh = plotH * v.toFloat() / yMax
            val x = leftPad + i * slot + (slot - bw) / 2f
            val y = topPad + plotH - bh
            val col = colors[i % colors.size]
            if (bh > 0f) {
                drawRoundRect(
                    color = col,
                    topLeft = Offset(x, y),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
            val valTxt = textMeasurer.measure(
                v.toString(),
                TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.ink)
            )
            drawText(
                valTxt,
                topLeft = Offset(x + bw / 2f - valTxt.size.width / 2f, (y - valTxt.size.height - 2.dp.toPx()).coerceAtLeast(0f))
            )
            val lblTxt = textMeasurer.measure(
                labels[i],
                TextStyle(fontSize = 10.sp, color = palette.mute)
            )
            drawText(
                lblTxt,
                topLeft = Offset(x + bw / 2f - lblTxt.size.width / 2f, topPad + plotH + 6.dp.toPx())
            )
        }
    }
}

@Composable
fun GroupedTargetActualBarChart(
    labels: List<String>,
    targets: List<Int>,
    actuals: List<Int>,
    barColors: List<Color>,
    modifier: Modifier = Modifier
) {
    val palette = LocalSolarPalette.current
    val textMeasurer = rememberTextMeasurer()
    val yMax = niceYMax(targets + actuals)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
    ) {
        val leftPad = 36.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 20.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        drawGridAndAxes(
            textMeasurer = textMeasurer,
            leftPad = leftPad,
            rightPad = rightPad,
            topPad = topPad,
            plotW = plotW,
            plotH = plotH,
            yMax = yMax,
            gridColor = palette.line,
            labelColor = palette.mute
        )

        val n = labels.size.coerceAtLeast(1)
        val slot = plotW / n
        val bw = minOf(26.dp.toPx(), slot * 0.32f)

        labels.forEachIndexed { i, lbl ->
            val cx = leftPad + i * slot + slot / 2f
            val tVal = targets.getOrElse(i) { 0 }
            val aVal = actuals.getOrElse(i) { 0 }

            val pairs = listOf(
                Triple(tVal, cx - bw - 2.dp.toPx(), Color(0xFF64748B).copy(alpha = 0.55f)),
                Triple(aVal, cx + 2.dp.toPx(), barColors[i % barColors.size])
            )
            pairs.forEach { (v, bx, col) ->
                val bh = plotH * v.toFloat() / yMax
                val y = topPad + plotH - bh
                if (bh > 0f) {
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(bx, y),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
                val vt = textMeasurer.measure(
                    v.toString(),
                    TextStyle(fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = palette.ink)
                )
                drawText(
                    vt,
                    topLeft = Offset(bx + bw / 2f - vt.size.width / 2f, (y - vt.size.height - 2.dp.toPx()).coerceAtLeast(0f))
                )
            }
            val lt = textMeasurer.measure(
                lbl,
                TextStyle(fontSize = 10.sp, color = palette.mute)
            )
            drawText(
                lt,
                topLeft = Offset(cx - lt.size.width / 2f, topPad + plotH + 6.dp.toPx())
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGridAndAxes(
    textMeasurer: TextMeasurer,
    leftPad: Float,
    rightPad: Float,
    topPad: Float,
    plotW: Float,
    plotH: Float,
    yMax: Int,
    gridColor: Color,
    labelColor: Color
) {
    for (k in 0..4) {
        val y = topPad + plotH * (1f - k / 4f)
        drawLine(
            color = gridColor,
            start = Offset(leftPad, y),
            end = Offset(size.width - rightPad, y),
            strokeWidth = 1.dp.toPx()
        )
        val lbl = (yMax * k / 4).toString()
        val measured = textMeasurer.measure(
            lbl,
            TextStyle(fontSize = 10.sp, color = labelColor)
        )
        drawText(
            measured,
            topLeft = Offset(leftPad - measured.size.width - 6.dp.toPx(), y - measured.size.height / 2f)
        )
    }
}
