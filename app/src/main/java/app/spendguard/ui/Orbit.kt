package app.spendguard.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spendguard.model.EnvelopeState
import app.spendguard.model.FLEXIBLE
import app.spendguard.model.MonthState
import kotlin.math.cos
import kotlin.math.sin

private val RingColors = listOf(Lime, Color(0xFF5DFFB0), Color(0xFF4FD8FF), Color(0xFF9DA7FF), Color(0xFFFF8FE0), Color(0xFFFFC46B), Color(0xFFB9F3E4), Color(0xFFFF9C7D))
private val Dim = Color(0xFF2B3346)
private val Track = Color(0xFF1B2130)

fun ringColor(s: MonthState, id: String): Color = RingColors[s.envelopes.indexOfFirst { it.id == id }.coerceAtLeast(0) % RingColors.size]

/** "Everything else" is hidden while the plan gives it nothing and nothing was spent from it. */
fun MonthState.shown() = envelopes.filterNot { it.id == FLEXIBLE && it.limit == 0L && it.spent == 0L }

/**
 * One ring per envelope, outermost first; its length is what is left. An empty envelope's ring breaks into dashes, red if overspent.
 * With [focus] set, only that ring is lit and [spending] is already taken off it.
 */
@Composable
fun Orbit(s: MonthState, size: Dp, modifier: Modifier = Modifier, focus: String? = null, spending: Long = 0, blocked: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val rings = s.shown().let { shown -> if (focus == null || shown.any { it.id == focus }) shown else s.envelopes }
    val dead = s.left <= 0
    val drawn = rings.map { e -> ring(e, s, focus, spending, dead, blocked) }
    Box(modifier.size(size), Alignment.Center) {
        // The same facts are written out next to the rings, so screen readers skip the drawing.
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val outer = this.size.minDimension / 2 - 8.dp.toPx()
            val step = minOf(15.dp.toPx(), outer * .52f / drawn.size)
            val w = step * .42f
            drawn.forEachIndexed { i, r ->
                val radius = outer - i * step
                val at = Offset(center.x - radius, center.y - radius); val box = Size(radius * 2, radius * 2)
                if (r.broken) drawArc(r.color, -90f, 360f, false, at, box, style = Stroke(w * .7f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 1.2f, w * 2.2f))))
                else {
                    drawArc(Track, -90f, 360f, false, at, box, style = Stroke(1.5.dp.toPx()))
                    if (r.part > 0f) drawArc(r.color, -90f, 360f * r.part, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
                    if (r.lit && r.part > 0f) {
                        val a = Math.toRadians(360.0 * r.part - 90)
                        drawCircle(Color.White, w * 1.05f, Offset(center.x + radius * cos(a).toFloat(), center.y + radius * sin(a).toFloat()))
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

private class Ring(val part: Float, val color: Color, val lit: Boolean, val broken: Boolean)

@Composable
private fun ring(e: EnvelopeState, s: MonthState, focus: String?, spending: Long, dead: Boolean, blocked: Boolean): Ring {
    val focused = focus == e.id
    val left = e.left - if (focused) spending else 0
    val part by animateFloatAsState(if (e.limit > 0) (left.toFloat() / e.limit).coerceIn(0f, 1f) else 0f, tween(600), label = "ring")
    val lit = focus == null || focused
    val broken = dead || (focused && blocked) || (left <= 0 && lit)
    val color by animateColorAsState(when {
        dead || (focused && blocked) || (lit && left < 0) -> Alarm
        !lit -> Dim
        left <= 0L -> Color(0xFF5A647C)
        else -> ringColor(s, e.id)
    }, tween(300), label = "ring colour")
    return Ring(part, color, lit, broken)
}

/** Planned savings as a wheel, one blade per month from the top, clockwise. */
@Composable
fun SavingsWheel(savings: List<Long>, initials: List<String>, current: Int, total: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val top = savings.max().coerceAtLeast(1)
    Box(modifier.size(250.dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val sweep = 360f / savings.size
            val inner = 62.dp.toPx(); val room = size.minDimension / 2 - inner
            savings.forEachIndexed { i, v ->
                val h = room * (.18f + .82f * v.coerceAtLeast(0) / top)
                val r = inner + h / 2
                drawArc(if (i == current) Lime else Color(0xFF39466B), -90f + i * sweep + sweep * .08f, sweep * .84f, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2), style = Stroke(h))
                val a = Math.toRadians(-90.0 + (i + .5) * sweep); val t = measurer.measure(initials[i], TextStyle(fontFamily = Saira, fontSize = 10.sp, color = if (i == current) Ice else Mist))
                val lr = inner - 11.dp.toPx()
                drawText(t, topLeft = Offset(center.x + lr * cos(a).toFloat() - t.size.width / 2, center.y + lr * sin(a).toFloat() - t.size.height / 2))
            }
        }
        Text(total, style = Figures, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun OrbitAmount(text: String, caption: String?, color: Color = Ice, size: Int = 32) {
    Text(text, style = Figures, fontSize = size.sp, lineHeight = (size + 4).sp, color = color)
    if (caption != null) Text(caption, style = MaterialTheme.typography.bodyMedium, color = Mist)
}
