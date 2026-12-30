package org.foodbridge.app.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Calm, editorial Material 3 shape scale for FoodBridge PRD v2.0 (§10).
 * Restrained radii keep lists, forms, and surfaces readable without loud pill-heavy styling.
 */
val FoodBridgeShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)
