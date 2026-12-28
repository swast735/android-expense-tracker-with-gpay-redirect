package app.spendguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spendguard.R

val Lime = Color(0xFFC8FF3D)
val Void = Color(0xFF06080F)
val Raised = Color(0xFF0E1322)
val Line = Color(0xFF2B3550)
val Mist = Color(0xFF9BA8C4)
val Ice = Color(0xFFF2F5FF)
val Alarm = Color(0xFFFF6B5E)
val Amber = Color(0xFFFFD27A)

private val Colors = darkColorScheme(
    primary = Lime, onPrimary = Color(0xFF121A00), primaryContainer = Color(0xFF2A3A08), onPrimaryContainer = Lime,
    secondary = Lime, onSecondary = Color(0xFF121A00), secondaryContainer = Color(0xFF1C2438), onSecondaryContainer = Ice,
    tertiary = Amber, tertiaryContainer = Color(0xFF2B2310), onTertiaryContainer = Amber,
    background = Void, onBackground = Ice, surface = Void, onSurface = Ice, surfaceVariant = Color(0xFF1B2234), onSurfaceVariant = Mist,
    surfaceContainerLow = Raised, surfaceContainer = Raised, surfaceContainerHigh = Color(0xFF121829), surfaceContainerHighest = Raised,
    inverseSurface = Color(0xFF1C2438), inverseOnSurface = Ice, inversePrimary = Lime,
    outline = Color(0xFF66738F), outlineVariant = Line,
    error = Alarm, onError = Color(0xFF2A0400), errorContainer = Color(0xFF2C1215), onErrorContainer = Color(0xFFFFB9B0),
)

val Saira = FontFamily(Font(R.font.saira_regular), Font(R.font.saira_medium, FontWeight.Medium), Font(R.font.saira_semibold, FontWeight.SemiBold))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Saira, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)
private val Type = Typography(
    headlineMedium = style(19, 25, FontWeight.SemiBold), headlineSmall = style(17, 23, FontWeight.SemiBold),
    titleLarge = style(16, 22, FontWeight.SemiBold), titleMedium = style(14, 20, FontWeight.SemiBold), titleSmall = style(13, 18, FontWeight.Medium),
    bodyLarge = style(14, 20), bodyMedium = style(12, 17), bodySmall = style(11, 15),
    labelLarge = style(13, 18, FontWeight.SemiBold), labelMedium = style(11, 15, FontWeight.Medium), labelSmall = style(11, 15),
)

/** Digits of equal width, so amounts line up in columns. */
val Figures = TextStyle(fontFamily = Saira, fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(Colors, typography = Type) {
        Surface(Modifier.fillMaxSize().drawBehind {
            drawRect(Void)
            drawRect(Brush.radialGradient(listOf(Color(0xFF151C30), Color.Transparent), Offset(size.width / 2, size.height * .26f), size.width * .95f))
        }, color = Color.Transparent, contentColor = Ice, content = content)
    }
}

@Composable
fun Panel(color: Color = Raised, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(14.dp), color, contentColorFor(color).let { if (it == Color.Unspecified) Ice else it }, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(14.dp), content = content)
    }

@Composable
fun Heading(text: String) = Text(text, Modifier.padding(top = 16.dp, bottom = 2.dp), style = MaterialTheme.typography.titleLarge)

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Mist)

/** A filled dot, or a hollow one for something still open. */
@Composable
fun Dot(color: Color, hollow: Boolean = false) = Box(Modifier.size(9.dp).clip(CircleShape).then(if (hollow) Modifier.border(2.dp, color, CircleShape) else Modifier.background(color)))

/** One line with a big answer on the right. */
@Composable
fun Readout(label: String, value: String, color: Color = Lime) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Raised).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(14.dp, 9.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f))
    Text(value, style = Figures, fontSize = 18.sp, color = color)
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit) = TextButton(onClick, shape = RectangleShape, contentPadding = PaddingValues(0.dp)) { Text(text) }
