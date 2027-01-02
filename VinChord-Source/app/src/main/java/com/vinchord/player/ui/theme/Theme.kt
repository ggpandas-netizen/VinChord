package com.vinchord.player.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.app.Activity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.R
import com.vinchord.player.data.local.ThemeMode
import com.vinchord.player.data.local.VinylFontOption
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.graphics.luminance

// Ivory White Matte Light palette
val VinylIvory = Color(0xFFF7F5EF)
val VinylWarmPaper = Color(0xFFEFECE4)
val VinylCardboard = Color(0xFFE3DFD4)
val VinylPill = Color(0xFFE8E4DA)
val VinylCharcoal = Color(0xFF161513)
val VinylMuted = Color(0xFF68645C)
val VinylAccent = Color(0xFFB8533B)
val LocalVinylDynamicAccent = androidx.compose.runtime.compositionLocalOf { VinylAccent }
val LocalVinylBackdropAccent = androidx.compose.runtime.compositionLocalOf { VinylAccent }
val VinylLyricsBlack = Color(0xFF0B0B0C)

// Greyish-Black Matte Dark palette (~12% luminance headroom so deep floating shadows remain clearly visible)
val VinylDarkBg = Color(0xFF1E1F22)
val VinylDarkSurface = Color(0xFF27282C)
val VinylDarkCard = Color(0xFF313338)
val VinylDarkText = Color(0xFFF4F2EC)
val VinylDarkMuted = Color(0xFFA6A8B0)

val LocalVinylHapticsEnabled = staticCompositionLocalOf { true }

// Consistent subtle LP sleeve corner structure used across all album covers app-wide
val VinylSleeveCornerRadius: Dp = 4.dp
val VinylSleeveShape = RoundedCornerShape(VinylSleeveCornerRadius)

val SatoshiFontFamily = FontFamily(
    Font(R.font.satoshi_regular, FontWeight.Normal),
    Font(R.font.satoshi_medium, FontWeight.Medium),
    Font(R.font.satoshi_bold, FontWeight.Bold),
    Font(R.font.satoshi_black, FontWeight.Black)
)

val LoraFontFamily = FontFamily(
    Font(R.font.lora_regular, FontWeight.Normal),
    Font(R.font.lora_medium, FontWeight.Medium),
    Font(R.font.lora_semibold, FontWeight.SemiBold),
    Font(R.font.lora_bold, FontWeight.Bold)
)

val PoppinsFontFamily = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

val DancingScriptFontFamily = FontFamily(
    Font(R.font.dancing_script_regular, FontWeight.Normal),
    Font(R.font.dancing_script_regular, FontWeight.Medium),
    Font(R.font.dancing_script_bold, FontWeight.SemiBold),
    Font(R.font.dancing_script_bold, FontWeight.Bold)
)

val PallyFontFamily = FontFamily(
    Font(R.font.pally_regular, FontWeight.Normal),
    Font(R.font.pally_medium, FontWeight.Medium),
    Font(R.font.pally_bold, FontWeight.SemiBold),
    Font(R.font.pally_bold, FontWeight.Bold)
)

val GambarinoFontFamily = FontFamily(
    Font(R.font.gambarino_regular, FontWeight.Normal),
    Font(R.font.gambarino_regular, FontWeight.Medium),
    Font(R.font.gambarino_regular, FontWeight.SemiBold),
    Font(R.font.gambarino_regular, FontWeight.Bold)
)

fun VinylFontOption.toFontFamily(): FontFamily = when (this) {
    VinylFontOption.SATOSHI -> SatoshiFontFamily
    VinylFontOption.LORA -> LoraFontFamily
    VinylFontOption.POPPINS -> PoppinsFontFamily
    VinylFontOption.DANCING_SCRIPT -> DancingScriptFontFamily
    VinylFontOption.PALLY -> PallyFontFamily
    VinylFontOption.GAMBARINO -> GambarinoFontFamily
}

data class VinylFontRoles(
    val title: FontFamily = SatoshiFontFamily,
    val subtitle: FontFamily = SatoshiFontFamily,
    val songTitle: FontFamily = SatoshiFontFamily,
    val uiText: FontFamily = SatoshiFontFamily,
    val lyrics: FontFamily = SatoshiFontFamily
)

val LocalVinylFontRoles = staticCompositionLocalOf { VinylFontRoles() }

private val LightColors = lightColorScheme(
    primary = VinylCharcoal,
    onPrimary = VinylIvory,
    primaryContainer = VinylCardboard,
    onPrimaryContainer = VinylCharcoal,
    secondary = VinylAccent,
    onSecondary = Color.White,
    secondaryContainer = VinylCharcoal,
    onSecondaryContainer = VinylIvory,
    tertiary = VinylMuted,
    onTertiary = VinylIvory,
    tertiaryContainer = VinylPill,
    onTertiaryContainer = VinylCharcoal,
    background = VinylIvory,
    onBackground = VinylCharcoal,
    surface = VinylWarmPaper,
    onSurface = VinylCharcoal,
    surfaceVariant = VinylPill,
    onSurfaceVariant = VinylMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = VinylIvory,
    surfaceContainerLow = Color(0xFFEEECE6),
    surfaceContainer = VinylWarmPaper,
    surfaceContainerHigh = VinylPill,
    surfaceContainerHighest = VinylCardboard,
    outline = VinylCardboard,
    outlineVariant = Color(0xFFD6D2C6)
)

private val DarkColors = darkColorScheme(
    primary = VinylDarkText,
    onPrimary = VinylDarkBg,
    primaryContainer = Color(0xFF312F2B),
    onPrimaryContainer = VinylDarkText,
    secondary = VinylAccent,
    onSecondary = Color.White,
    secondaryContainer = VinylDarkText,
    onSecondaryContainer = VinylDarkBg,
    tertiary = VinylDarkMuted,
    onTertiary = VinylDarkBg,
    tertiaryContainer = VinylDarkCard,
    onTertiaryContainer = VinylDarkText,
    background = VinylDarkBg,
    onBackground = VinylDarkText,
    surface = VinylDarkSurface,
    onSurface = VinylDarkText,
    surfaceVariant = VinylDarkCard,
    onSurfaceVariant = VinylDarkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF141311),
    surfaceContainerLow = Color(0xFF201F1C),
    surfaceContainer = VinylDarkSurface,
    surfaceContainerHigh = VinylDarkCard,
    surfaceContainerHighest = Color(0xFF3A3833),
    outline = Color(0xFF45423C),
    outlineVariant = Color(0xFF34322D)
)

private fun opticalScale(family: FontFamily): Float =
    if (family == PoppinsFontFamily) 0.93f else 1.0f

private fun opticalTrack(family: FontFamily, base: Float, poppinsDelta: Float): Float =
    if (family == PoppinsFontFamily) base + poppinsDelta else base

private fun buildVinylTypography(roles: VinylFontRoles): Typography {
    val tScale = opticalScale(roles.title)
    val sScale = opticalScale(roles.subtitle)
    val uScale = opticalScale(roles.uiText)
    return Typography(
        displaySmall = TextStyle(
            fontFamily = roles.title,
            fontWeight = FontWeight.Bold,
            fontSize = (34f * tScale).sp,
            lineHeight = (40f * tScale).sp,
            letterSpacing = opticalTrack(roles.title, -0.7f, -0.25f).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = roles.title,
            fontWeight = FontWeight.Bold,
            fontSize = (32f * tScale).sp,
            lineHeight = (38f * tScale).sp,
            letterSpacing = opticalTrack(roles.title, -0.6f, -0.25f).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = roles.title,
            fontWeight = FontWeight.SemiBold,
            fontSize = (24f * tScale).sp,
            lineHeight = (30f * tScale).sp,
            letterSpacing = opticalTrack(roles.title, -0.3f, -0.20f).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = roles.title,
            fontWeight = FontWeight.SemiBold,
            fontSize = (21f * tScale).sp,
            lineHeight = (27f * tScale).sp,
            letterSpacing = opticalTrack(roles.title, -0.25f, -0.18f).sp
        ),
        titleLarge = TextStyle(
            fontFamily = roles.title,
            fontWeight = FontWeight.SemiBold,
            fontSize = (20f * tScale).sp,
            lineHeight = (26f * tScale).sp,
            letterSpacing = opticalTrack(roles.title, -0.25f, -0.18f).sp
        ),
        titleMedium = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.SemiBold,
            fontSize = (15.5f * uScale).sp,
            lineHeight = (21f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, -0.05f, -0.15f).sp
        ),
        titleSmall = TextStyle(
            fontFamily = roles.subtitle,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14.5f * sScale).sp,
            lineHeight = (20f * sScale).sp,
            letterSpacing = opticalTrack(roles.subtitle, 0f, -0.15f).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.Normal,
            fontSize = (15f * uScale).sp,
            lineHeight = (22f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, 0f, -0.12f).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.Normal,
            fontSize = (14f * uScale).sp,
            lineHeight = (20f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, 0f, -0.12f).sp
        ),
        bodySmall = TextStyle(
            fontFamily = roles.subtitle,
            fontWeight = FontWeight.Normal,
            fontSize = (13f * sScale).sp,
            lineHeight = (18f * sScale).sp,
            letterSpacing = opticalTrack(roles.subtitle, 0f, -0.10f).sp
        ),
        labelLarge = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14f * uScale).sp,
            lineHeight = (19f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, 0f, -0.18f).sp
        ),
        labelMedium = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.Medium,
            fontSize = (12f * uScale).sp,
            lineHeight = (16f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, 0f, -0.12f).sp
        ),
        labelSmall = TextStyle(
            fontFamily = roles.uiText,
            fontWeight = FontWeight.Medium,
            fontSize = (11f * uScale).sp,
            lineHeight = (14f * uScale).sp,
            letterSpacing = opticalTrack(roles.uiText, 0f, -0.10f).sp
        )
    )
}


private val AmoledColors = darkColorScheme(
    primary = Color(0xFFF5F5F5),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF1A1A1A),
    onPrimaryContainer = Color(0xFFF5F5F5),
    secondary = Color(0xFFC84B31),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF161616),
    onSurfaceVariant = Color(0xFFA0A0A0),
    outline = Color(0xFF2C2C2C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF000000)
)

@Composable
fun vinylSwitchColors(): SwitchColors {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        SwitchDefaults.colors(
            checkedThumbColor = Color(0xFF121212),
            checkedTrackColor = Color(0xFFF5F3EE),
            checkedBorderColor = Color(0xFFF5F3EE),
            uncheckedThumbColor = Color(0xFFD6D2CA),
            uncheckedTrackColor = Color(0xFF34322F),
            uncheckedBorderColor = Color(0xFF6B6760)
        )
    } else {
        SwitchDefaults.colors(
            checkedThumbColor = Color(0xFFFBF9F4),
            checkedTrackColor = Color(0xFF161513),
            checkedBorderColor = Color(0xFF161513),
            uncheckedThumbColor = Color(0xFFFFFFFF),
            uncheckedTrackColor = Color(0xFFD5D0C5),
            uncheckedBorderColor = Color(0xFF8C867B)
        )
    }
}

@Composable
fun VinChordTheme(
    themeMode: ThemeMode,
    hapticsEnabled: Boolean = true,
    titleFont: VinylFontOption = VinylFontOption.SATOSHI,
    subtitleFont: VinylFontOption = VinylFontOption.SATOSHI,
    songTitleFont: VinylFontOption = VinylFontOption.SATOSHI,
    uiTextFont: VinylFontOption = VinylFontOption.SATOSHI,
    lyricsFont: VinylFontOption = VinylFontOption.SATOSHI,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }
    val roles = VinylFontRoles(
        title = titleFont.toFontFamily(),
        subtitle = subtitleFont.toFontFamily(),
        songTitle = songTitleFont.toFontFamily(),
        uiText = uiTextFont.toFontFamily(),
        lyrics = lyricsFont.toFontFamily()
    )
    val baseDensity = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val uiWidthScale = when {
        screenWidthDp < 365 -> 0.92f
        screenWidthDp < 430 -> 1.00f
        screenWidthDp < 600 -> 1.04f
        else -> 1.10f
    }
    val adaptiveFontScale = (baseDensity.fontScale * uiWidthScale).coerceIn(0.85f, 1.24f)
    val adaptiveDensity = Density(density = baseDensity.density, fontScale = adaptiveFontScale)

    val baseScheme = when {
        themeMode == ThemeMode.AMOLED -> AmoledColors
        useDark -> DarkColors
        else -> LightColors
    }
    val verifiedScheme = remember(baseScheme) { baseScheme.withVerifiedContrast() }
    val smoothOnBg by animateColorAsState(
        targetValue = verifiedScheme.onBackground,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "themeOnBg"
    )
    val smoothOnSurface by animateColorAsState(
        targetValue = verifiedScheme.onSurface,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "themeOnSurface"
    )
    val smoothOnSurfaceVariant by animateColorAsState(
        targetValue = verifiedScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "themeOnSurfaceVariant"
    )
    val smoothPrimary by animateColorAsState(
        targetValue = verifiedScheme.primary,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "themePrimary"
    )
    val liveContrastScheme = verifiedScheme.copy(
        primary = smoothPrimary,
        onBackground = smoothOnBg,
        onSurface = smoothOnSurface,
        onSurfaceVariant = smoothOnSurfaceVariant
    )

    CompositionLocalProvider(
        LocalDensity provides adaptiveDensity,
        LocalVinylHapticsEnabled provides hapticsEnabled,
        LocalVinylFontRoles provides roles
    ) {
        MaterialTheme(
            colorScheme = liveContrastScheme,
            typography = buildVinylTypography(roles),
            content = content
        )
    }
}

fun Modifier.subtleMotionBlur(radius: Dp, enabled: Boolean = true): Modifier {
    if (!enabled || radius <= 0.1.dp) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius = radius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        this
    }
}

fun formatDurationMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

/**
 * Soft studio floating drop shadow that stays clearly visible on both Ivory Matte Light
 * and Greyish-Black Dark backgrounds (dual ambient + contact shadow + subtle dark-mode rim).
 */
fun Modifier.floatingAlbumShadow(
    cornerRadius: Dp = VinylSleeveCornerRadius,
    isDark: Boolean = false,
    elevationScale: Float = 1f
): Modifier {
    val elev = ((if (isDark) 11f else 9f) * elevationScale).coerceIn(2f, 20f).dp
    val ambient = Color.Black.copy(alpha = if (isDark) 0.56f else 0.22f)
    val spot = Color.Black.copy(alpha = if (isDark) 0.68f else 0.28f)
    return this.shadow(
        elevation = elev,
        shape = if (cornerRadius == VinylSleeveCornerRadius) VinylSleeveShape else RoundedCornerShape(cornerRadius),
        ambientColor = ambient,
        spotColor = spot,
        clip = false
    )
}
