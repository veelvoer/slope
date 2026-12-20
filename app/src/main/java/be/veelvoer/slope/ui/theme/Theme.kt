package be.veelvoer.slope.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import be.veelvoer.slope.data.Settings
import be.veelvoer.slope.data.ThemeMode
import be.veelvoer.slope.domain.ActivityState

// Hand-made snowy blue / orange fallback palette (Android < 12 or dynamic color off)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0B63C9), onPrimary = Color.White, primaryContainer = Color(0xFFD6E6FF), onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFFC25400), onSecondary = Color.White, secondaryContainer = Color(0xFFFFDCC3), onSecondaryContainer = Color(0xFF301400),
    tertiary = Color(0xFF00696B), onTertiary = Color.White, tertiaryContainer = Color(0xFF9CF1F3), onTertiaryContainer = Color(0xFF002021),
    background = Color(0xFFF6FAFF), surface = Color(0xFFF6FAFF), onBackground = Color(0xFF0D1B2A), onSurface = Color(0xFF0D1B2A),
    surfaceVariant = Color(0xFFDCE4F0), onSurfaceVariant = Color(0xFF414A57), outline = Color(0xFF727A88),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF4FC), surfaceContainer = Color(0xFFE8EFF8),
    surfaceContainerHigh = Color(0xFFE2EAF4), surfaceContainerHighest = Color(0xFFDCE4EF),
)
private val DarkScheme = darkColorScheme(
    primary = Color(0xFFA9C8FF), onPrimary = Color(0xFF00315F), primaryContainer = Color(0xFF004788), onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFFFFB784), onSecondary = Color(0xFF4F2500), secondaryContainer = Color(0xFF723600), onSecondaryContainer = Color(0xFFFFDCC3),
    tertiary = Color(0xFF80D5D7), onTertiary = Color(0xFF003738), tertiaryContainer = Color(0xFF004F51), onTertiaryContainer = Color(0xFF9CF1F3),
    background = Color(0xFF0A1118), surface = Color(0xFF0A1118), onBackground = Color(0xFFE0E8F2), onSurface = Color(0xFFE0E8F2),
    surfaceVariant = Color(0xFF3A4350), onSurfaceVariant = Color(0xFFBFC8D6), outline = Color(0xFF8A93A1),
    surfaceContainerLowest = Color(0xFF060C12), surfaceContainerLow = Color(0xFF111A23), surfaceContainer = Color(0xFF151F29),
    surfaceContainerHigh = Color(0xFF1F2A35), surfaceContainerHighest = Color(0xFF2A3541),
)

/** State colours used in the timeline, chips and map. */
object StateColors {
    val lift = Color(0xFFF5A623)   // amber
    val pause = Color(0xFF8E9AAF)  // slate
    val ride = Color(0xFF1E88FF)   // blue
    fun of(s: ActivityState) = when (s) { ActivityState.LIFT -> lift; ActivityState.PAUSE -> pause; ActivityState.RIDE -> ride }
}

val LocalReduceMotion = staticCompositionLocalOf { false }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SlopeTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val ctx = LocalContext.current
    var scheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme else -> LightScheme
    }
    if (dark && settings.amoled) scheme = scheme.copy(background = Color.Black, surface = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF080808), surfaceContainer = Color(0xFF101010),
        surfaceContainerHigh = Color(0xFF181818), surfaceContainerHighest = Color(0xFF202020))
    CompositionLocalProvider(LocalReduceMotion provides settings.reduceMotion) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = if (settings.reduceMotion) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp),
                large = RoundedCornerShape(32.dp), extraLarge = RoundedCornerShape(44.dp)),
            typography = SlopeTypography(),
            content = content,
        )
    }
}

/** Expressive type scale: heavier weights and tighter, bolder display styles. */
@Composable
fun SlopeTypography(): Typography {
    val base = Typography()
    fun TextStyle.bold(w: FontWeight = FontWeight.ExtraBold) = copy(fontWeight = w)
    return base.copy(
        displayLarge = base.displayLarge.bold(), displayMedium = base.displayMedium.bold(), displaySmall = base.displaySmall.bold(),
        headlineLarge = base.headlineLarge.bold(FontWeight.Bold), headlineMedium = base.headlineMedium.bold(FontWeight.Bold),
        headlineSmall = base.headlineSmall.bold(FontWeight.Bold), titleLarge = base.titleLarge.bold(FontWeight.Bold),
        titleMedium = base.titleMedium.bold(FontWeight.SemiBold), labelLarge = base.labelLarge.bold(FontWeight.Bold),
        labelMedium = base.labelMedium.bold(FontWeight.SemiBold),
    )
}

/** Monster numerals for the recording screen. */
val HugeSpeed = TextStyle(fontSize = 168.sp, lineHeight = 150.sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both), platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false), fontWeight = FontWeight.Black, fontFamily = FontFamily.SansSerif, letterSpacing = (-6).sp)
