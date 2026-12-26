package de.jonte.kamera.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FocusState
import de.jonte.kamera.core.FocusUiState
import de.jonte.kamera.core.GridMode
import de.jonte.kamera.core.Histogram
import de.jonte.kamera.core.PeakingFrame
import de.jonte.kamera.ui.theme.Accent
import de.jonte.kamera.ui.theme.Ink
import de.jonte.kamera.ui.theme.Paper
import de.jonte.kamera.ui.theme.PillBackground
import de.jonte.kamera.ui.theme.PillBorder

/** Small rounded button used for all top pills and option chips. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Accent else PillBackground)
            .border(1.dp, if (active) Color.Transparent else PillBorder, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> Paper.copy(alpha = 0.35f)
                active -> Ink
                else -> Paper
            },
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

/** Keeps the live preview close to the look that will be saved: vignette and a warm wash. */
@Composable
fun LookOverlay(look: FilmLook, modifier: Modifier = Modifier) {
    if (look == FilmLook.STANDARD) return
    Canvas(modifier.fillMaxSize()) {
        if (look.vignette > 0f) {
            val strength = (look.vignette * 0.65f).coerceIn(0f, 0.8f)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = strength)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = kotlin.math.hypot(size.width.toDouble(), size.height.toDouble()).toFloat() * 0.62f,
                ),
            )
        }
        when (look) {
            FilmLook.WARM -> drawRect(Color(0xFFFF9A4D).copy(alpha = 0.06f))
            FilmLook.CCD -> drawRect(Color(0xFFFF8A3D).copy(alpha = 0.08f))
            FilmLook.FUJI -> drawRect(Color(0xFF5FB0A8).copy(alpha = 0.04f))
            FilmLook.MONO -> drawRect(Color(0xFF808080).copy(alpha = 0.10f))
            else -> Unit
        }
    }
}

@Composable
fun GridOverlay(grid: GridMode, modifier: Modifier = Modifier) {
    if (grid == GridMode.OFF) return
    Canvas(modifier.fillMaxSize()) {
        val color = Color.White.copy(alpha = 0.32f)
        val stroke = 1.dp.toPx()
        fun vLine(fraction: Float) = drawLine(color, Offset(size.width * fraction, 0f), Offset(size.width * fraction, size.height), stroke)
        fun hLine(fraction: Float) = drawLine(color, Offset(0f, size.height * fraction), Offset(size.width, size.height * fraction), stroke)
        when (grid) {
            GridMode.THIRDS -> {
                vLine(1f / 3f); vLine(2f / 3f); hLine(1f / 3f); hLine(2f / 3f)
            }
            GridMode.FOURTHS -> {
                vLine(0.25f); vLine(0.5f); vLine(0.75f); hLine(0.25f); hLine(0.5f); hLine(0.75f)
            }
            GridMode.GOLDEN -> {
                vLine(0.382f); vLine(0.618f); hLine(0.382f); hLine(0.618f)
                vLine(0.236f); vLine(0.764f); hLine(0.236f); hLine(0.764f)
            }
            GridMode.OFF -> Unit
        }
    }
}

/** Draws the histogram as simple bars in a dark rounded box. */
@Composable
fun HistogramOverlay(histogram: Histogram?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(128.dp)
            .background(PillBackground, RoundedCornerShape(12.dp))
            .border(1.dp, PillBorder, RoundedCornerShape(12.dp)),
    ) {
        Canvas(Modifier.fillMaxSize().padding(6.dp).height(54.dp)) {
            val bins = histogram?.normalized ?: FloatArray(64)
            val gap = 1.dp.toPx()
            val barWidth = ((size.width - gap * (bins.size - 1)) / bins.size).coerceAtLeast(1f)
            bins.forEachIndexed { index, value ->
                val h = (value.coerceIn(0f, 1f)) * (size.height - 2.dp.toPx())
                if (h > 0f) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.85f),
                        topLeft = Offset(index * (barWidth + gap), size.height - h),
                        size = Size(barWidth, h),
                    )
                }
            }
        }
    }
}

/** Draws bright dots on sharp edges (focus peaking). */
@Composable
fun PeakingOverlay(peaking: PeakingFrame?, modifier: Modifier = Modifier) {
    if (peaking == null) return
    val points = remember(peaking) {
        val list = ArrayList<Offset>(peaking.width * peaking.height / 8)
        for (y in 0 until peaking.height) {
            for (x in 0 until peaking.width) {
                if (peaking.isEdge(x, y)) list.add(Offset(x + 0.5f, y + 0.5f))
            }
        }
        list
    }
    Canvas(modifier.fillMaxSize()) {
        if (points.isEmpty()) return@Canvas
        val sx = size.width / peaking.width
        val sy = size.height / peaking.height
        val scaled = points.map { Offset(it.x * sx, it.y * sy) }
        drawPoints(
            points = scaled,
            pointMode = PointMode.Points,
            color = Accent.copy(alpha = 0.9f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/** Focus reticle that follows the tap. Shows a lock badge when focus is locked. */
@Composable
fun FocusReticle(focus: FocusUiState, modifier: Modifier = Modifier) {
    val point = focus.point ?: return
    val textMeasurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxSize()) {
        val cx = point.x * size.width
        val cy = point.y * size.height
        val radius = 34.dp.toPx()
        val ringColor = when (focus.state) {
            FocusState.LOCKED -> Accent
            FocusState.FOCUSED -> Color.White
            FocusState.FOCUSING -> Color.White.copy(alpha = 0.7f)
            FocusState.IDLE -> Color.White.copy(alpha = 0.5f)
        }
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = ringColor, radius = radius, center = Offset(cx, cy), style = stroke)
        // corner ticks
        val tick = 7.dp.toPx()
        val inner = radius + 5.dp.toPx()
        drawLine(ringColor, Offset(cx - inner, cy - inner), Offset(cx - inner + tick, cy - inner), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx - inner, cy - inner), Offset(cx - inner, cy - inner + tick), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx + inner, cy - inner), Offset(cx + inner - tick, cy - inner), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx + inner, cy - inner), Offset(cx + inner, cy - inner + tick), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx - inner, cy + inner), Offset(cx - inner + tick, cy + inner), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx - inner, cy + inner), Offset(cx - inner, cy + inner - tick), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx + inner, cy + inner), Offset(cx + inner - tick, cy + inner), stroke.width, StrokeCap.Round)
        drawLine(ringColor, Offset(cx + inner, cy + inner), Offset(cx + inner, cy + inner - tick), stroke.width, StrokeCap.Round)

        if (focus.state == FocusState.LOCKED) {
            val label = "AF-LOCK"
            val layout = textMeasurer.measure(
                text = label,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Ink, letterSpacing = 0.5.sp),
            )
            val badgeW = layout.size.width + 12.dp.toPx()
            val badgeH = layout.size.height + 6.dp.toPx()
            val left = cx + radius * 0.75f
            val top = cy - radius - badgeH
            drawRoundRect(
                color = Accent,
                topLeft = Offset(left, top),
                size = Size(badgeW, badgeH),
                cornerRadius = CornerRadius(badgeH / 2f),
            )
            drawText(layout, topLeft = Offset(left + 6.dp.toPx(), top + 3.dp.toPx()))
        }
    }
}

/** Vertical slider for the Pro strip. Drag or tap anywhere on the track. */
@Composable
fun VerticalSlider(
    label: String,
    valueText: String,
    progress: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = valueText,
            color = if (enabled) Paper else Paper.copy(alpha = 0.4f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
        Box(
            modifier = Modifier
                .width(34.dp)
                .weight(1f)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        onChange((1f - down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f))
                        drag(down.id) { change ->
                            change.consume()
                            onChange((1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f))
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val trackW = 4.dp.toPx()
                val cx = size.width / 2f
                val trackColor = Color.White.copy(alpha = 0.25f)
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(cx - trackW / 2f, 0f),
                    size = Size(trackW, size.height),
                    cornerRadius = CornerRadius(trackW / 2f),
                )
                val y = size.height * (1f - progress.coerceIn(0f, 1f))
                if (enabled) {
                    drawRoundRect(
                        color = Accent,
                        topLeft = Offset(cx - trackW / 2f, y),
                        size = Size(trackW, size.height - y),
                        cornerRadius = CornerRadius(trackW / 2f),
                    )
                }
                drawCircle(
                    color = if (enabled) Paper else Paper.copy(alpha = 0.45f),
                    radius = 6.5.dp.toPx(),
                    center = Offset(cx, y),
                )
            }
        }
        Text(
            text = label,
            color = if (enabled) Paper.copy(alpha = 0.8f) else Paper.copy(alpha = 0.35f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}
