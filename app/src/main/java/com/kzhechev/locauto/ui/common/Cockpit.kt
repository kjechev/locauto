package com.kzhechev.locauto.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kzhechev.locauto.ui.theme.Display
import java.io.File
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** The instrument panel keeps its own colors, dark in both themes like a real one. */
object Panel {
    val top = Color(0xFF2A2D34)
    val bottom = Color(0xFF0B0C10)
    val text = Color(0xFFF5F5F7)
    val dim = Color(0xFFB4B8C2)
    val glow = Color(0xFFFF7A1A)
    val hot = Color(0xFFFF3D2E)
    val track = Color(0xFF3A3E47)
    val mark = Color(0xFF5CE1E6)
}

/** A dark panel with a woven carbon pattern, or the car's photo behind a shade. */
@Composable
fun PanelBox(modifier: Modifier = Modifier, photo: File? = null, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier.clip(shape)
            .background(Brush.verticalGradient(listOf(Panel.top, Panel.bottom)))
            .drawBehind { carbon() }
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x11FFFFFF))), shape),
    ) {
        if (photo != null) {
            AsyncImage(photo, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.matchParentSize()
                    .background(Brush.verticalGradient(listOf(Color(0x99000000), Color(0xE6000000)))),
            )
        }
        content()
    }
}

private fun DrawScope.carbon() {
    val step = 7.dp.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(Color(0x0DFFFFFF), Offset(x, size.height), Offset(x + size.height, 0f), step / 2.6f)
        x += step
    }
}

private const val START = 150f
private const val SWEEP = 240f

/** A scale that leaves the average around the middle. */
fun gaugeMax(value: Double, reference: Double?): Int =
    (ceil(maxOf(value * 1.25, (reference ?: value) * 1.7) / 2) * 2).toInt().coerceAtLeast(4)

/**
 * A dial like the ones in the car. [reference] is marked on the scale, for example the figure promised by
 * the manufacturer. Null [value] leaves the needle at rest.
 */
@Composable
fun Gauge(
    value: Double?,
    max: Int,
    text: String,
    unit: String,
    description: String,
    modifier: Modifier = Modifier,
    reference: Double? = null,
) {
    val target = ((value ?: 0.0) / max).toFloat().coerceIn(0f, 1f)
    val needle = remember { Animatable(0f) }
    LaunchedEffect(target) { needle.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Box(
        modifier.aspectRatio(1.15f).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 12.dp.toPx()
            val radius = minOf(size.width / 2, size.height / 1.55f) - stroke
            val center = Offset(size.width / 2, radius + stroke)
            fun at(angle: Float, distance: Float): Offset {
                val rad = Math.toRadians(angle.toDouble())
                return Offset(center.x + distance * cos(rad).toFloat(), center.y + distance * sin(rad).toFloat())
            }
            val topLeft = Offset(center.x - radius, center.y - radius)
            val box = Size(radius * 2, radius * 2)
            drawArc(Panel.track, START, SWEEP, false, topLeft, box, style = Stroke(stroke, cap = StrokeCap.Round))
            if (needle.value > 0f) {
                // A soft halo first, then the lit arc itself.
                for ((width, alpha) in listOf(2.1f to 0.16f, 1.5f to 0.22f, 1f to 1f)) {
                    drawArc(
                        Brush.linearGradient(
                            listOf(Panel.glow, Panel.hot), topLeft, Offset(topLeft.x + box.width, topLeft.y),
                        ),
                        START, SWEEP * needle.value, false, topLeft, box, alpha,
                        Stroke(stroke * width, cap = StrokeCap.Round),
                    )
                }
            }
            for (i in 0..20) {
                val major = i % 5 == 0
                val angle = START + SWEEP * i / 20
                drawLine(
                    if (major) Panel.text else Panel.dim.copy(alpha = 0.5f),
                    at(angle, radius - stroke * 1.1f), at(angle, radius - stroke * if (major) 2.1f else 1.6f),
                    if (major) 2.5.dp.toPx() else 1.2.dp.toPx(),
                )
            }
            if (reference != null && reference <= max) {
                val angle = START + SWEEP * (reference / max).toFloat()
                drawLine(
                    Panel.mark, at(angle, radius - stroke * 0.8f), at(angle, radius + stroke * 0.8f),
                    4.dp.toPx(), StrokeCap.Round,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Panel.text, style = MaterialTheme.typography.displayLarge, maxLines = 1)
            Text(unit, color = Panel.dim, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Mechanical counter wheels, one per digit. */
@Composable
fun OdometerDigits(km: Int, description: String, modifier: Modifier = Modifier, small: Boolean = false) {
    val digits = km.toString().padStart(6, '0')
    val leading = digits.length - km.toString().length
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(if (small) 2.dp else 3.dp),
    ) {
        digits.forEachIndexed { index, digit ->
            Box(
                Modifier.clip(RoundedCornerShape(if (small) 4.dp else 6.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF050506), Color(0xFF35383F), Color(0xFF050506))))
                    .padding(horizontal = if (small) 4.dp else 7.dp, vertical = if (small) 1.dp else 3.dp),
            ) {
                Text(
                    digit.toString(), fontFamily = Display, fontWeight = FontWeight.Bold,
                    fontSize = if (small) 16.sp else 26.sp,
                    color = if (index < leading) Panel.dim.copy(alpha = 0.45f) else Panel.text,
                )
            }
        }
    }
}
