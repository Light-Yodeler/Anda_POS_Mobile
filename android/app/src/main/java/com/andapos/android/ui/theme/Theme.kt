package com.andapos.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andapos.android.R

object AndaColors {
    val CanvasCream = Color(0xFFFCF9F0)
    val WarmPaper = Color(0xFFF3F1E8)
    val PaperCard = Color(0xFFFFFDF8)
    val BrandForest = Color(0xFF163F31)
    val LeafGreen = Color(0xFF3E7659)
    val SunAmber = Color(0xFFF0A63B)
    val AmberWash = Color(0xFFF7E7D1)
    val AmberText = Color(0xFF7D500E)
    val InkDark = Color(0xFF16231D)
    val MutedSage = Color(0xFF718078)
    val Hairline = Color(0xFFD9DDD5)
    val Terracotta = Color(0xFFBB4D3E)
    val TerracottaBg = Color(0xFFF6E3DF)
    val SageSuccess = Color(0xFF59A46F)
    val SageBg = Color(0xFFE6F3EA)
    val ReceiptBg = Color(0xFFFFF8EA)
    val ReceiptBorder = Color(0xFFE6C68E)
}

val EbGaramond = FontFamily(
    Font(R.font.eb_garamond_semibold, FontWeight.SemiBold),
    Font(R.font.eb_garamond_bold, FontWeight.Bold)
)

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold)
)

private val AndaColorScheme = lightColorScheme(
    primary = AndaColors.BrandForest,
    onPrimary = Color.White,
    primaryContainer = AndaColors.LeafGreen,
    onPrimaryContainer = Color.White,
    secondary = AndaColors.SunAmber,
    onSecondary = AndaColors.InkDark,
    secondaryContainer = AndaColors.AmberWash,
    onSecondaryContainer = AndaColors.InkDark,
    tertiary = AndaColors.LeafGreen,
    background = AndaColors.WarmPaper,
    onBackground = AndaColors.InkDark,
    surface = AndaColors.PaperCard,
    onSurface = AndaColors.InkDark,
    surfaceVariant = AndaColors.CanvasCream,
    onSurfaceVariant = AndaColors.MutedSage,
    outline = AndaColors.Hairline,
    error = AndaColors.Terracotta,
    onError = Color.White,
    errorContainer = AndaColors.TerracottaBg,
    onErrorContainer = AndaColors.Terracotta
)

val AndaTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = EbGaramond,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        color = AndaColors.InkDark
    ),
    headlineLarge = TextStyle(
        fontFamily = EbGaramond,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        color = AndaColors.InkDark
    ),
    headlineMedium = TextStyle(
        fontFamily = EbGaramond,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = AndaColors.InkDark
    ),
    titleLarge = TextStyle(
        fontFamily = EbGaramond,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        color = AndaColors.InkDark
    ),
    titleMedium = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
        color = AndaColors.InkDark
    ),
    bodyLarge = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
        color = AndaColors.InkDark
    ),
    bodyMedium = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
        color = AndaColors.InkDark
    ),
    bodySmall = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
        color = AndaColors.MutedSage
    ),
    labelLarge = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

val AndaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AndaPosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AndaColorScheme,
        typography = AndaTypography,
        shapes = AndaShapes,
        content = content
    )
}

