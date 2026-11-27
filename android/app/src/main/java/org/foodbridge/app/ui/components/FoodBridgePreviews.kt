package org.foodbridge.app.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.foodbridge.app.core.theme.FoodBridgeTheme
import org.foodbridge.app.core.theme.UrgentAmber
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.foodbridge.app.ui.screens.auth.AuthUiState
import org.foodbridge.app.ui.screens.auth.LoginScreenContent
import org.foodbridge.app.ui.screens.auth.OnboardingScreen
import org.foodbridge.app.ui.screens.volunteer.VolunteerTaskElevatedCard

@Preview(
    name = "Donor Dashboard (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 760
)
@Preview(
    name = "Donor Dashboard (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
    heightDp = 760
)
@Preview(
    name = "Donor Dashboard (Large Font 1.35x)",
    showBackground = true,
    fontScale = 1.35f,
    widthDp = 390,
    heightDp = 900
)
@Composable
fun DonorEditorialDashboardPreview() {
    FoodBridgeTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                EditorialWelcomeHero(
                    eyebrow = "COMMUNITY FOOD SHARING",
                    title = "Hello, Meera Nair",
                    subtitle = "Share extra meals safely with nearby volunteers and shelters.",
                    icon = Icons.Default.VolunteerActivism,
                    actionText = "Donate surplus food",
                    actionIcon = Icons.Default.Add,
                    onActionClick = {}
                )
                EditorialStatStrip(
                    stats = listOf(
                        EditorialStatItem("48.5 kg", "Food Rescued", highlighted = true),
                        EditorialStatItem("121", "Meals Served", highlighted = true),
                        EditorialStatItem("2", "Active Offers")
                    )
                )
                EditorialSegmentedTabs(
                    options = listOf("Active (2)", "Completed (5)", "All (7)"),
                    selectedIndex = 0,
                    onSelect = {}
                )
                FoodBridgeLegalComplianceCard(donorCategory = "INDIVIDUAL")
            }
        }
    }
}

@Preview(
    name = "Volunteer Dispatch & Stepper (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 720
)
@Preview(
    name = "Volunteer Dispatch & Stepper (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
    heightDp = 720
)
@Composable
fun VolunteerDispatchPreview() {
    FoodBridgeTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                EditorialSegmentedTabs(
                    options = listOf("Direct (3)", "NGO Aid (2)", "Mine (1)"),
                    selectedIndex = 0,
                    onSelect = {}
                )
                MilestoneStepper(
                    steps = listOf("Assigned", "Collected", "In Transit", "Delivered"),
                    completedCount = 2
                )
                VolunteerTaskElevatedCard(
                    task = VolunteerTaskDto(
                        taskId = "task-preview-1",
                        claimId = "claim-preview-1",
                        channelType = "DIRECT_VOLUNTEER",
                        status = "COLLECTED",
                        donationTitle = "Home-Prepared Appam & Vegetable Stew",
                        portions = 16,
                        claimedQuantity = 16.0,
                        collectedQuantity = 16.0,
                        pickupAddress = "Panampilly Nagar, Kochi",
                        pickupLat = 9.9635,
                        pickupLon = 76.2940,
                        dropoffAddress = "Ernakulam South Community Kitchen",
                        dropoffLat = 9.9692,
                        dropoffLon = 76.2904,
                        distanceKm = 2.1,
                        estimatedMinutes = 16,
                        consumeBy = "2026-11-26T16:30:00Z"
                    ),
                    onClick = {}
                )
                FoodBridgeLegalComplianceCard(donorCategory = "BUSINESS")
            }
        }
    }
}

@Preview(
    name = "Onboarding B&W Kinetic Hero",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Preview(
    name = "Onboarding B&W Hero (Large Font 1.35x)",
    showBackground = true,
    fontScale = 1.35f,
    widthDp = 390,
    heightDp = 844
)
@Composable
fun OnboardingHeroPreview() {
    FoodBridgeTheme {
        OnboardingScreen()
    }
}

@Preview(
    name = "Auth Log In Screen",
    showBackground = true,
    widthDp = 390,
    heightDp = 980
)
@Composable
fun LoginSignInPreview() {
    FoodBridgeTheme {
        LoginScreenContent(
            uiState = AuthUiState(),
            initialTab = 0
        )
    }
}

@Preview(
    name = "Auth Create Account Screen",
    showBackground = true,
    widthDp = 390,
    heightDp = 1080
)
@Composable
fun LoginCreateAccountPreview() {
    FoodBridgeTheme {
        LoginScreenContent(
            uiState = AuthUiState(),
            initialTab = 1
        )
    }
}
