package br.bernardo.meuanalisador.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.bernardo.meuanalisador.model.WeeklyPoint
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val PALETTE = listOf(
    Color(0xFF0E7C6B),
    Color(0xFFE07A5F),
    Color(0xFF3B82F6),
    Color(0xFFD97706),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899)
)

private val WEEKDAYS_SHORT = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
private val DATE_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy")

fun formatDurationSeconds(seconds: Long?): String {
    if (seconds == null || seconds < 0) return "—"
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60} min"
        seconds < 86400 -> {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            if (m == 0L) "${h}h" else "${h}h ${m}m"
        }
        else -> {
            val d = seconds / 86400
            val h = (seconds % 86400) / 3600
            if (h == 0L) "${d}d" else "${d}d ${h}h"
        }
    }
}

fun formatIsoDateBr(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    return runCatching { LocalDateTime.parse(iso).toLocalDate().format(DATE_BR) }
        .recoverCatching { LocalDate.parse(iso).format(DATE_BR) }
        .getOrDefault(iso.take(10))
}

fun weekdayName(index: Int): String = WEEKDAYS_SHORT.getOrElse(index) { "—" }

@Composable
fun ScoreRingCanvas(
    score: Int,
    modifier: Modifier = Modifier
) {
    val clamped = score.coerceIn(0, 100)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = when {
        clamped >= 70 -> Color(0xFF0E7C6B)
        clamped >= 45 -> Color(0xFFD97706)
        else -> Color(0xFFDC2626)
    }

    Box(modifier = modifier.size(136.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(136.dp)) {
            val strokeWidth = 14.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * (clamped / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$clamped",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = activeColor
            )
            Text(
                text = "de 100",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SplitBarCanvas(
    items: List<Pair<String, Double>>,
    modifier: Modifier = Modifier
) {
    val visible = items.take(6).filter { it.second > 0.0 }
    val total = visible.sumOf { it.second }.coerceAtLeast(1.0)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(trackColor)
        ) {
            var x = 0f
            visible.forEachIndexed { idx, (_, pct) ->
                val w = (pct / total).toFloat() * size.width
                drawRect(
                    color = PALETTE[idx % PALETTE.size],
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height)
                )
                x += w
            }
        }
        Spacer(Modifier.height(8.dp))
        visible.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowItems.forEach { pair ->
                    val idx = visible.indexOf(pair)
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(PALETTE[idx % PALETTE.size])
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${pair.first} (${pair.second.roundToInt()}%)",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                    }
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun WeeklyBarChartCanvas(
    points: List<WeeklyPoint>,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) {
        Text(
            text = "Sem dados semanais suficientes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val sampled = if (points.size <= 24) points else points.takeLast(24)
    val maxVal = sampled.maxOf { it.count }.coerceAtLeast(1)
    val barColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        if (points.size > 24) {
            Text(
                text = "Mostrando as últimas 24 semanas (de ${points.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            val slot = size.width / sampled.size
            val barW = (slot * 0.68f).coerceAtLeast(4f)
            val usableH = size.height - 8f
            drawLine(
                color = baseColor,
                start = Offset(0f, usableH),
                end = Offset(size.width, usableH),
                strokeWidth = 2f
            )
            sampled.forEachIndexed { idx, pt ->
                val h = (pt.count.toFloat() / maxVal) * (usableH - 8f)
                val x = idx * slot + (slot - barW) / 2f
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, usableH - h),
                    size = Size(barW, h.coerceAtLeast(2f)),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatIsoDateBr(sampled.first().weekStartIso),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "pico: $maxVal/sem",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatIsoDateBr(sampled.last().weekStartIso),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun Heatmap7x24Canvas(
    matrix: List<List<Int>>,
    modifier: Modifier = Modifier
) {
    val maxCell = matrix.flatten().maxOrNull()?.coerceAtLeast(1) ?: 1
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 34.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("0h", "6h", "12h", "18h", "23h").forEach { lbl ->
                Text(
                    text = lbl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        for (d in 0 until 7) {
            val row = matrix.getOrNull(d).orEmpty()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = WEEKDAYS_SHORT[d],
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.width(34.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(14.dp)
                ) {
                    val gap = 2f
                    val cellW = (size.width - gap * 23f) / 24f
                    for (h in 0 until 24) {
                        val v = row.getOrNull(h) ?: 0
                        val color = if (v == 0) {
                            emptyColor
                        } else {
                            val alpha = 0.22f + 0.78f * (v.toFloat() / maxCell)
                            activeColor.copy(alpha = alpha)
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(h * (cellW + gap), 0f),
                            size = Size(cellW.coerceAtLeast(2f), size.height),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }
            }
        }
    }
}
