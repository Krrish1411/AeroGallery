package io.github.krrish1411.aerogallery.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge.RgbHistogram
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

/**
 * Responsive RGB + Luminance histogram measuring exact rendered pixel width
 * and guarding zero-value bins cleanly (DESIGN.md Section 7).
 */
@Composable
fun SvgHistogramChart(
    histogram: RgbHistogram?,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val greenColor = if (colors.isDark) AeroTokens.HistogramGreen else Color(0xFF15803D)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
            .background(colors.bgSurfaceAlt)
            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "RGB Histogram",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChannelLegendDot("R", AeroTokens.HistogramRed)
                ChannelLegendDot("G", greenColor)
                ChannelLegendDot("B", AeroTokens.HistogramBlue)
                ChannelLegendDot("L", colors.textSecondary)
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (histogram == null) {
                Text(
                    text = "Histogram unavailable for this media",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            } else {
                Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
                    val maxBin = maxOf(
                        histogram.red.maxOrNull() ?: 0,
                        histogram.green.maxOrNull() ?: 0,
                        histogram.blue.maxOrNull() ?: 0,
                        histogram.luminance.maxOrNull() ?: 0,
                    ).coerceAtLeast(1)

                    // Subtle quarter grid lines
                    for (step in 1..3) {
                        val x = size.width * (step / 4f)
                        drawLine(
                            color = colors.borderHairline,
                            start = androidx.compose.ui.geometry.Offset(x, 0f),
                            end = androidx.compose.ui.geometry.Offset(x, size.height),
                            strokeWidth = 1f,
                        )
                    }

                    fun drawChannel(bins: IntArray, strokeColor: Color, fillAlpha: Float) {
                        if (bins.isEmpty()) return
                        val stepX = size.width / (bins.size - 1).coerceAtLeast(1)
                        val linePath = Path()
                        val fillPath = Path()
                        fillPath.moveTo(0f, size.height)
                        bins.forEachIndexed { idx, value ->
                            val x = idx * stepX
                            val normalized = (value.toFloat() / maxBin.toFloat()).coerceIn(0f, 1f)
                            val y = size.height - (normalized * size.height * 0.94f)
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                            }
                            fillPath.lineTo(x, y)
                        }
                        fillPath.lineTo(size.width, size.height)
                        fillPath.close()

                        drawPath(path = fillPath, color = strokeColor.copy(alpha = fillAlpha))
                        drawPath(path = linePath, color = strokeColor, style = Stroke(width = 2f))
                    }

                    drawChannel(histogram.luminance, colors.textSecondary.copy(alpha = 0.7f), 0.14f)
                    drawChannel(histogram.red, AeroTokens.HistogramRed, 0.12f)
                    drawChannel(histogram.green, greenColor, 0.12f)
                    drawChannel(histogram.blue, AeroTokens.HistogramBlue, 0.12f)
                }
            }
        }
    }
}

@Composable
private fun ChannelLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Aero.colors.textSecondary,
        )
    }
}
