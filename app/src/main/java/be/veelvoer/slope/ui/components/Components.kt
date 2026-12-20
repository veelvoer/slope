package be.veelvoer.slope.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.R
import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.Segment
import be.veelvoer.slope.domain.TrackPoint
import be.veelvoer.slope.ui.theme.LocalReduceMotion
import be.veelvoer.slope.ui.theme.StateColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable fun stateLabel(s: ActivityState) = stringResource(when (s) {
    ActivityState.LIFT -> R.string.state_lift; ActivityState.PAUSE -> R.string.state_pause; ActivityState.RIDE -> R.string.state_ride })

/** Big rounded chip that morphs its shape/colour with the state. */
@Composable
fun StateChip(state: ActivityState, confidence: Float? = null, modifier: Modifier = Modifier) {
    val color by animateColorAsState(StateColors.of(state), spring(stiffness = Spring.StiffnessMediumLow), label = "chip")
    val corner by animateDpAsState(when (state) { ActivityState.RIDE -> 48.dp; ActivityState.LIFT -> 14.dp; ActivityState.PAUSE -> 28.dp },
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "chipShape")
    val label = stateLabel(state)
    Surface(color = color, contentColor = Color.White, shape = RoundedCornerShape(corner),
        modifier = modifier.semantics { contentDescription = label + (confidence?.let { " ${(it * 100).toInt()}%" } ?: "") }) {
        Text(label.uppercase() + (confidence?.let { "  ${(it * 100).toInt()}%" } ?: ""),
            style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp))
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, unit: String = "", accent: Color = MaterialTheme.colorScheme.primary) {
    Surface(modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $value $unit" },
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.headlineLarge, color = accent, maxLines = 1)
                if (unit.isNotEmpty()) Text(" $unit", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

/** Colour-coded day timeline; tap a segment to select it. */
@Composable
fun Timeline(points: List<TrackPoint>, segments: List<Segment>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    if (points.isEmpty()) return
    val t0 = points.first().timeMs; val span = (points.last().timeMs - t0).coerceAtLeast(1)
    val desc = stringResource(R.string.timeline_desc, segments.size)
    Canvas(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp)).semantics { contentDescription = desc }
        .pointerInput(segments) {
            detectTapGestures { o ->
                val t = t0 + (o.x / size.width * span).toLong()
                val i = segments.indexOfFirst { t >= points[it.startIdx].timeMs && t <= points[it.endIdx].timeMs + 1000 }
                if (i >= 0) onSelect(i)
            }
        }) {
        segments.forEachIndexed { i, s ->
            val x0 = (points[s.startIdx].timeMs - t0).toFloat() / span * size.width
            val x1 = ((points[s.endIdx].timeMs + 1000 - t0).toFloat() / span * size.width).coerceAtMost(size.width)
            val h = if (s.state == ActivityState.RIDE) size.height else if (s.state == ActivityState.LIFT) size.height * 0.62f else size.height * 0.32f
            drawRect(StateColors.of(s.state).copy(alpha = if (selected < 0 || selected == i) 1f else 0.45f),
                Offset(x0, size.height - h), Size((x1 - x0).coerceAtLeast(1.5f), h))
        }
    }
}

/** Compact line chart (downsampled, so it stays smooth for 10 h days). Optional marker at [mark]. */
@Composable
fun LineChart(values: List<Float>, color: Color, modifier: Modifier = Modifier, fill: Boolean = true, mark: Int = -1,
              label: String = "", minY: Float? = null, maxY: Float? = null) {
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val desc = label
    Canvas(modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = desc }) {
        if (values.size < 2) return@Canvas
        val step = (values.size / 500).coerceAtLeast(1)
        val ds = values.filterIndexed { i, _ -> i % step == 0 }
        val lo = minY ?: ds.min(); val hi = (maxY ?: ds.max()).let { if (it - lo < 1e-3f) lo + 1f else it }
        fun y(v: Float) = size.height - (v - lo) / (hi - lo) * size.height * 0.92f - size.height * 0.04f
        for (k in 0..3) drawLine(track, Offset(0f, size.height * k / 3f), Offset(size.width, size.height * k / 3f), 1.5f)
        val p = Path()
        ds.forEachIndexed { i, v -> val x = i.toFloat() / (ds.size - 1) * size.width; if (i == 0) p.moveTo(x, y(v)) else p.lineTo(x, y(v)) }
        if (fill) { val f = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(f, color.copy(alpha = 0.18f)) }
        drawPath(p, color, style = Stroke(5f, cap = StrokeCap.Round))
        if (mark in values.indices) { val x = mark.toFloat() / (values.size - 1) * size.width
            drawCircle(color, 12f, Offset(x, y(values[mark]))); drawLine(color.copy(0.5f), Offset(x, 0f), Offset(x, size.height), 2f) }
    }
}

/** Hold-to-stop button: fills while pressed, fires after [holdMs]. Big enough for gloves. */
@Composable
fun HoldButton(label: String, hint: String, onDone: () -> Unit, modifier: Modifier = Modifier, holdMs: Int = 1200,
               container: Color = MaterialTheme.colorScheme.error, content: Color = MaterialTheme.colorScheme.onError) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    var pressed by remember { mutableStateOf(false) }
    val corner by animateDpAsState(if (pressed) 36.dp else 60.dp, spring(dampingRatio = 0.5f, stiffness = 300f), label = "hold")
    Box(modifier.height(120.dp).clip(RoundedCornerShape(corner)).background(container.copy(alpha = 0.85f))
        .semantics(mergeDescendants = true) {
            contentDescription = "$label. $hint"; role = Role.Button
            onClick(label = label) { onDone(); true } // TalkBack users double-tap instead of holding
        }
        .pointerInput(Unit) {
            detectTapGestures(onPress = {
                pressed = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val job = scope.launch { progress.snapTo(0f); progress.animateTo(1f, tween(holdMs, easing = LinearEasing)); if (progress.value >= 1f) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onDone() } }
                tryAwaitRelease(); job.cancel(); pressed = false; scope.launch { progress.animateTo(0f, tween(if (reduce) 0 else 250)) }
            })
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().drawBehind { drawRect(container, size = Size(size.width * progress.value, size.height)) })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.headlineMedium, color = content)
            Text(hint, style = MaterialTheme.typography.labelLarge, color = content.copy(alpha = 0.85f), textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })

@Preview @Composable private fun ChipPreview() = MaterialTheme { Column { ActivityState.entries.forEach { StateChip(it, 0.9f) } } }
