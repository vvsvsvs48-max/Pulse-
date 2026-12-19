package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.HeartRateZone
import com.example.model.RoutePoint
import com.example.ui.theme.AmberZone
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.HeartCrimson
import com.example.ui.theme.PulseOrange
import com.example.ui.theme.SkyRoute
import com.example.ui.theme.TelemetryNumberStyle
import com.example.ui.theme.VioletZone

fun zoneColor(zone: HeartRateZone): Color = when (zone) {
    HeartRateZone.REST -> SkyRoute
    HeartRateZone.ZONE_1 -> SkyRoute
    HeartRateZone.ZONE_2 -> EmeraldLive
    HeartRateZone.ZONE_3 -> AmberZone
    HeartRateZone.ZONE_4 -> PulseOrange
    HeartRateZone.ZONE_5 -> HeartCrimson
}

@Composable
fun HeartRatePulseRing(
    bpm: Int,
    maxHr: Int,
    isStreaming: Boolean,
    deviceName: String?,
    batteryLevel: Int,
    modifier: Modifier = Modifier
) {
    val zone = HeartRateZone.forBpm(bpm, maxHr)
    val accent = if (isStreaming && bpm > 0) zoneColor(zone) else MaterialTheme.colorScheme.outline

    val infiniteTransition = rememberInfiniteTransition(label = "hr_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isStreaming && bpm > 0) 1.07f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (bpm > 40) (60_000 / bpm.coerceIn(45, 210)) else 900,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val fillRatio = if (bpm > 0 && maxHr > 0) (bpm.toFloat() / maxHr.toFloat()).coerceIn(0.08f, 1f) else 0f

    Box(
        modifier = modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 14.dp.toPx()
            val radius = (size.minDimension / 2f) - strokePx
            // Outer glow ring when streaming
            if (isStreaming && bpm > 0) {
                drawCircle(
                    color = accent.copy(alpha = 0.14f),
                    radius = radius * pulseScale,
                    style = Stroke(width = strokePx * 1.4f)
                )
            }
            // Background gauge arc
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            // Active HR arc
            if (fillRatio > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(SkyRoute, EmeraldLive, AmberZone, PulseOrange, accent)
                    ),
                    startAngle = 135f,
                    sweepAngle = 270f * fillRatio,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = "Heart Rate",
                    tint = accent,
                    modifier = Modifier.size((16f * pulseScale).dp)
                )
                Text(
                    text = if (isStreaming && bpm > 0) "Z${zone.zoneNumber} • ${zone.title.uppercase()}" else "NO SENSOR",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent
                )
            }

            Text(
                text = if (bpm > 0) "$bpm" else "--",
                style = TelemetryNumberStyle.copy(fontSize = 48.sp, lineHeight = 52.sp),
                color = MaterialTheme.colorScheme.onBackground
            )

            Text(
                text = "BPM",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!deviceName.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    val batText = if (batteryLevel in 0..100) " • $batteryLevel%" else ""
                    Text(
                        text = "$deviceName$batText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun HeartRateSparklineChart(
    samples: List<Int>,
    maxHr: Int,
    modifier: Modifier = Modifier
) {
    val lineColor = HeartCrimson
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(12.dp)
    ) {
        if (samples.size < 2) {
            Text(
                text = "Connect a GoBoult, boAt, or BLE Heart Rate monitor to view live BPM curve",
                style = MaterialTheme.typography.bodyMedium,
                color = labelColor,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val minVal = (samples.minOrNull() ?: 50).coerceAtMost(70) - 5
                val maxVal = (samples.maxOrNull() ?: maxHr).coerceAtLeast(minVal + 20) + 5
                val range = (maxVal - minVal).coerceAtLeast(1).toFloat()

                // Horizontal reference lines
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    val y = size.height * frac
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val path = Path()
                val fillPath = Path()
                val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

                samples.forEachIndexed { idx, bpm ->
                    val x = idx * stepX
                    val y = size.height - (((bpm - minVal) / range) * size.height)
                    if (idx == 0) {
                        path.moveTo(x, y)
                        fillPath.moveTo(x, size.height)
                        fillPath.lineTo(x, y)
                    } else {
                        path.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == samples.lastIndex) {
                        fillPath.lineTo(x, size.height)
                        fillPath.close()
                    }
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.32f), Color.Transparent)
                    )
                )
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

@Composable
fun RoutePathCanvas(
    routePoints: List<RoutePoint>,
    modifier: Modifier = Modifier,
    lineColor: Color = PulseOrange
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            // Subtle topo grid
            val cols = 4
            val rows = 3
            for (i in 1 until cols) {
                val x = size.width * (i / cols.toFloat())
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            }
            for (j in 1 until rows) {
                val y = size.height * (j / rows.toFloat())
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }

            if (routePoints.size >= 2) {
                val minLat = routePoints.minOf { it.lat }
                val maxLat = routePoints.maxOf { it.lat }
                val minLng = routePoints.minOf { it.lng }
                val maxLng = routePoints.maxOf { it.lng }
                val latSpan = (maxLat - minLat).coerceAtLeast(0.0002)
                val lngSpan = (maxLng - minLng).coerceAtLeast(0.0002)

                val path = Path()
                var startOffset = Offset.Zero
                var endOffset = Offset.Zero

                routePoints.forEachIndexed { idx, pt ->
                    val x = (((pt.lng - minLng) / lngSpan) * size.width).toFloat()
                    val y = (size.height - ((pt.lat - minLat) / latSpan) * size.height).toFloat()
                    val offset = Offset(x, y)
                    if (idx == 0) {
                        path.moveTo(x, y)
                        startOffset = offset
                    } else {
                        path.lineTo(x, y)
                    }
                    endOffset = offset
                }

                drawPath(
                    path = path,
                    color = lineColor.copy(alpha = 0.25f),
                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(color = EmeraldLive, radius = 5.dp.toPx(), center = startOffset)
                drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = endOffset)
                drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = endOffset)
            }
        }
        if (routePoints.size < 2) {
            Text(
                text = "GPS route trace appears once movement begins",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).padding(12.dp)
            )
        }
    }
}

@Composable
fun HrZoneBreakdownBar(
    hrSamples: List<Long>,
    maxHr: Int,
    modifier: Modifier = Modifier
) {
    if (hrSamples.isEmpty()) return
    val counts = IntArray(5)
    hrSamples.forEach { bpm ->
        val z = HeartRateZone.forBpm(bpm.toInt(), maxHr)
        val idx = (z.zoneNumber - 1).coerceIn(0, 4)
        counts[idx]++
    }
    val total = counts.sum().coerceAtLeast(1)
    val zoneColors = listOf(SkyRoute, EmeraldLive, AmberZone, PulseOrange, HeartCrimson)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            counts.forEachIndexed { idx, count ->
                if (count > 0) {
                    Box(
                        modifier = Modifier
                            .weight(count.toFloat() / total.toFloat())
                            .fillMaxSize()
                            .background(zoneColors[idx])
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            counts.forEachIndexed { idx, count ->
                val pct = (count * 100) / total
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(zoneColors[idx])
                    )
                    Text(
                        text = "Z${idx + 1} $pct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

fun formatDuration(seconds: Long): String {
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

fun formatDistance(meters: Double, unit: String): String {
    val value = if (unit == "mi") meters / 1609.344 else meters / 1000.0
    return String.format("%.2f %s", value, unit)
}

fun formatPace(durationSeconds: Long, distanceMeters: Double, unit: String): String {
    if (distanceMeters < 30.0 || durationSeconds <= 0L) return "--:--"
    val unitDist = if (unit == "mi") distanceMeters / 1609.344 else distanceMeters / 1000.0
    if (unitDist <= 0.01) return "--:--"
    val secPerUnit = (durationSeconds / unitDist).toLong().coerceIn(0L, 5999L)
    val mins = secPerUnit / 60
    val secs = secPerUnit % 60
    return String.format("%d:%02d /%s", mins, secs, unit)
}
