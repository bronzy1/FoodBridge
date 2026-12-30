package org.foodbridge.app.core.theme

import androidx.compose.ui.graphics.Color

// ==========================================
// FOODBRIDGE PRD v2.0 DESIGN SYSTEM TOKENS (§10)
// ==========================================
// Calm, editorial, human-centered palette grounded in Kerala community warmth.
val PrdWarmIvory = Color(0xFFF7F5EF)      // Canvas & neutral surfaces
val PrdForestGreen = Color(0xFF244C3A)    // Primary actions & headers
val PrdSage = Color(0xFFA7B99E)           // Supportive panels & secondary accents
val PrdHarvest = Color(0xFFE7B873)        // Deadline highlights (use sparingly)
val PrdCharcoal = Color(0xFF252923)       // Primary text
val PrdDivider = Color(0xFFD9DED6)        // Hairline borders & separators

// Derived Light Mode supporting tokens (WCAG AA >= 4.5:1 verified)
val PrdForestDeep = Color(0xFF1A382B)
val PrdForestLight = Color(0xFF3A6551)
val PrdForestContainer = Color(0xFFDCE5D7)     // Soft Sage-Forest tint
val PrdForestOnContainer = Color(0xFF193528)   // 10.27:1 on PrdForestContainer
val PrdSageContainer = Color(0xFFE6ECE2)       // Calm supportive panel surface
val PrdSageBorder = Color(0xFFC5CFC0)
val PrdHarvestText = Color(0xFF7A5216)         // 6.32:1 on PrdWarmIvory (text/icons)
val PrdHarvestContainer = Color(0xFFF6E5C6)    // Soft Harvest highlight tint
val PrdHarvestOnContainer = Color(0xFF5C3E0E)  // 7.88:1 on PrdHarvestContainer

// Derived Dark Mode tokens (deep forest / charcoal hues, WCAG AA >= 4.5:1 verified)
val PrdDarkCanvas = Color(0xFF121714)
val PrdDarkSurface = Color(0xFF18201B)
val PrdDarkSurfaceElevated = Color(0xFF202A24)
val PrdDarkSurfaceHigh = Color(0xFF28342D)
val PrdDarkDivider = Color(0xFF313D35)
val PrdDarkDividerSubtle = Color(0xFF415046)
val PrdDarkPrimary = Color(0xFFA7B99E)         // 8.70:1 on DarkCanvas, 7.99:1 on DarkSurface
val PrdDarkOnPrimary = Color(0xFF14271D)       // 7.53:1 on PrdDarkPrimary
val PrdDarkPrimaryContainer = Color(0xFF244C3A)
val PrdDarkOnPrimaryContainer = Color(0xFFE2ECDD) // 7.96:1 on PrdDarkPrimaryContainer
val PrdDarkSecondaryContainer = Color(0xFF23332A)
val PrdDarkOnSecondaryContainer = Color(0xFFDCE5D7) // 10.28:1
val PrdDarkTextPrimary = Color(0xFFEAE8E1)     // 14.79:1 on DarkCanvas
val PrdDarkTextSecondary = Color(0xFFBCC4B8)   // 10.12:1 on DarkCanvas
val PrdDarkHarvestContainer = Color(0xFF4A3617)
val PrdDarkOnHarvestContainer = Color(0xFFF6E2BF) // 9.04:1

// ==========================================
// LEGACY COMPATIBILITY TOKEN MAPPINGS
// ==========================================
// Remapped to PRD v2.0 palette so all existing callers adopt the new system without breakage.
val ForestGreenPrimary = PrdForestGreen
val ForestGreenDeep = PrdForestDeep
val ForestGreenLight = PrdForestLight
val ForestGreenContainer = PrdForestContainer
val ForestGreenOnContainer = PrdForestOnContainer

// Secondary Palette: Sage & Supporting Greens
val SageMuted = PrdSage
val SageLightContainer = PrdSageContainer
val SageBorder = PrdSageBorder
val FreshGreen = Color(0xFF3A6551)

// Neutral Surfaces & Canvases (Warm Ivory)
val WarmCanvas = PrdWarmIvory
val SurfacePureWhite = Color(0xFFFFFFFF)
val SurfaceCard = Color(0xFFFFFFFF)
val SurfaceSubtle = Color(0xFFEFEDE6)
val SurfaceHover = Color(0xFFE7E4DC)

// Hairline Borders & Dividers
val BorderHairline = PrdDivider
val BorderSubtle = PrdSageBorder
val BorderFocused = PrdForestGreen

// High-Contrast Typography Tokens (>= 4.5:1 against Warm Ivory)
val TextPrimary = PrdCharcoal
val TextSecondary = Color(0xFF52584E)   // 6.72:1 on Warm Ivory
val TextTertiary = Color(0xFF5E645A)    // 5.59:1 on Warm Ivory
val TextOnDark = PrdWarmIvory

// Aliases for compatibility
val PrimaryText = TextPrimary
val SecondaryText = TextSecondary

// Semantic Urgency & Food Safety Tokens (Light + Dark paired helpers below)
val UrgentAmber = PrdHarvestText
val UrgentAmberContainer = PrdHarvestContainer
val UrgentAmberText = PrdHarvestOnContainer

val DangerRed = Color(0xFFA62828)       // 6.52:1 on Warm Ivory
val DangerRedContainer = Color(0xFFF9DFDD)
val DangerRedText = Color(0xFF6E1616)   // 9.29:1 on DangerRedContainer

val SuccessGreen = Color(0xFF244C3A)
val SuccessGreenContainer = Color(0xFFDBEADF)
val SuccessGreenText = Color(0xFF19432F) // 8.94:1 on SuccessGreenContainer

val InfoBlue = Color(0xFF254E70)
val InfoBlueContainer = Color(0xFFDDE9F2)
val InfoBlueText = Color(0xFF1E3D59)    // 9.11:1 on InfoBlueContainer

// Dark-mode semantic badge containers (for theme-aware status & pathway chips)
val DarkSuccessContainer = Color(0xFF1C3A2B)
val DarkSuccessText = Color(0xFFCBE6D4) // 9.36:1 on DarkSuccessContainer
val DarkInfoContainer = Color(0xFF1B3347)
val DarkInfoText = Color(0xFFC9DFF2)    // 9.51:1 on DarkInfoContainer
val DarkNeutralContainer = Color(0xFF28312B)
val DarkNeutralText = Color(0xFFD8DDD4) // 9.72:1 on DarkNeutralContainer

// Food Category Tints (subtle editorial washes)
val CategoryMeals = Color(0xFFEAECE6)
val CategoryBakery = Color(0xFFF4ECDE)
val CategoryProduce = Color(0xFFE4ECE6)
val CategoryDairy = Color(0xFFECEAE4)

// Dark Mode Compatibility Aliases
val DarkCanvas = PrdDarkCanvas
val DarkSurface = PrdDarkSurface
val DarkSurfaceSubtle = PrdDarkSurfaceElevated
val DarkOutline = PrdDarkDivider
val DarkOutlineSubtle = PrdDarkDividerSubtle
val DarkForestPrimary = PrdDarkPrimary
val DarkOnPrimary = PrdDarkOnPrimary
val DarkPrimaryContainer = PrdDarkPrimaryContainer
val DarkOnPrimaryContainer = PrdDarkOnPrimaryContainer
val DarkSecondary = PrdSage
val DarkOnSecondary = PrdDarkOnPrimary
val DarkSecondaryContainer = PrdDarkSecondaryContainer
val DarkTextPrimary = PrdDarkTextPrimary
val DarkTextSecondary = PrdDarkTextSecondary
val DarkError = Color(0xFFF2A5A0)       // 8.46:1 on DarkSurface
val DarkErrorContainer = Color(0xFF5F1F1B)
val DarkOnErrorContainer = Color(0xFFFCE4E2) // 10.21:1
val DarkAmber = PrdHarvest              // 9.12:1 on DarkSurface
val DarkAmberContainer = PrdDarkHarvestContainer
val DarkOnAmberContainer = PrdDarkOnHarvestContainer
