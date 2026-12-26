package com.example.adaptiq.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// =========================================================================
// Adapt-IQ Premium Research Visual Design System — Color Tokens
// =========================================================================

// Core Backgrounds & Surfaces
val BackgroundDark = Color(0xFF10131B)
val BackgroundSecondary = Color(0xFF181D28)
val SurfaceElevated = Color(0xFF1C2331)
val SurfaceElevatedVariant = Color(0xFF273244)
val SurfaceCard = Color(0xFF202836)

// Accents
val AccentTeal = Color(0xFFABBEFF)
val AccentTealDark = Color(0xFF899FE0)
val AccentBlue = Color(0xFFF4BC99)
val AccentBlueDark = Color(0xFFC8865E)

// Typography / Content
val TextPrimary = Color(0xFFF4F7FC)
val TextSecondary = Color(0xFFC6CFDF)
val TextMuted = Color(0xFFA4B2C7)
val TextDark = Color(0xFF06101E)

// Borders & Dividers
val BorderSubtle = Color(0xFF414D63)
val BorderLight = Color(0xFF647590)
val BorderTealFocus = Color(0xFFABBEFF)

// Status & Semantic Feedback
val StatusSuccess = Color(0xFF80DBAA)
val StatusSuccessContainer = Color(0xFF0D3322)
val StatusWarning = Color(0xFFFFC66D)
val StatusWarningContainer = Color(0xFF3D2A08)
val StatusError = Color(0xFFFF7D86)
val StatusErrorContainer = Color(0xFF3E1216)
val StatusInfo = Color(0xFFF4BC99)
val StatusInfoContainer = Color(0xFF132247)

// Premium Ambient Gradients
val BackgroundGlowBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF202940),
        BackgroundDark,
        BackgroundDark
    )
)

val CardGradientBrush = Brush.verticalGradient(
    colors = listOf(
        SurfaceElevatedVariant.copy(alpha = 0.85f),
        SurfaceElevated
    )
)

val TealGradientBrush = Brush.horizontalGradient(
    colors = listOf(
        AccentBlue,
        AccentTeal
    )
)

val AccentGlowBrush = Brush.radialGradient(
    colors = listOf(
        AccentTeal.copy(alpha = 0.25f),
        Color.Transparent
    )
)