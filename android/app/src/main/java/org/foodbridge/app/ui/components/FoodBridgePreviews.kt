package org.foodbridge.app.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.foodbridge.app.core.theme.FoodBridgeTheme
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.models.RankedOfferDto
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.foodbridge.app.ui.screens.auth.AuthUiState
import org.foodbridge.app.ui.screens.auth.LoginScreenContent
import org.foodbridge.app.ui.screens.auth.OnboardingScreen
import org.foodbridge.app.ui.screens.recipient.RecipientPrivacyNoticeBanner
import org.foodbridge.app.ui.screens.recipient.SuggestedMatchCard
import org.foodbridge.app.ui.screens.volunteer.VolunteerTaskElevatedCard
import org.foodbridge.app.ui.screens.volunteer.VolunteerTimestampedTimelineCard

@Preview(
    name = "PRD v2.0 Donor Dashboard (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 760
)
@Preview(
    name = "PRD v2.0 Donor Dashboard (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
    heightDp = 760
)
@Preview(
    name = "PRD v2.0 Donor Dashboard (Font 1.35x)",
    showBackground = true,
    fontScale = 1.35f,
    widthDp = 390,
    heightDp = 920
)
@Composable
fun DonorEditorialDashboardPreview() {
    FoodBridgeTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Science,
                            contentDescription = "Sample data",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Sample / Simulated Data — demo only",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                EditorialWelcomeHero(
                    eyebrow = "COMMUNITY FOOD SHARING",
                    title = "Hello, Anjali Menon",
                    subtitle = "Human-verified form • Share surplus food with organizations, individuals, or both.",
                    icon = Icons.Default.VolunteerActivism,
                    actionText = "List surplus food",
                    actionIcon = Icons.Default.Add,
                    onActionClick = {}
                )
                EditorialSegmentedTabs(
                    options = listOf("Organization", "Individual", "Both"),
                    selectedIndex = 2,
                    onSelect = {}
                )
                EditorialStatStrip(
                    stats = listOf(
                        EditorialStatItem("48.5 kg", "Delivered\nWeight", highlighted = true),
                        EditorialStatItem("121", "Est. Meals\n(Delivered)", highlighted = true),
                        EditorialStatItem("2", "Active\nOffers")
                    )
                )
                UrgencyBadge(hoursLeft = 1.4)
                FoodBridgeLegalComplianceCard(donorCategory = "INDIVIDUAL")
            }
        }
    }
}

@Preview(
    name = "PRD v2.0 Recipient Match (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 700
)
@Preview(
    name = "PRD v2.0 Recipient Match (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
    heightDp = 700
)
@Preview(
    name = "PRD v2.0 Recipient Match (Font 1.35x)",
    showBackground = true,
    fontScale = 1.35f,
    widthDp = 390,
    heightDp = 820
)
@Composable
fun RecipientSuggestedMatchPreview() {
    FoodBridgeTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                RecipientPrivacyNoticeBanner()
                SuggestedMatchCard(
                    offer = RankedOfferDto(
                        donation = DonationDto(
                            id = "don-preview-1",
                            donorOrgName = "Azad Hotel & Bakery, Palayam",
                            donorDisplayLabel = "Azad Kitchen, Palayam",
                            isLocationMasked = true,
                            title = "Vegetable Sadhya Surplus Trays",
                            foodCategory = "COOKED_MEALS",
                            vegNonVeg = "VEG",
                            totalQuantity = 40.0,
                            availableQuantity = 24.0,
                            claimedQuantity = 16.0,
                            unit = "PORTIONS",
                            estimatedPortions = 40,
                            preparationTimestamp = "2026-12-29T10:30:00Z",
                            consumeByTimestamp = "2026-12-29T15:00:00Z",
                            pickupStartTimestamp = "2026-12-29T11:30:00Z",
                            pickupEndTimestamp = "2026-12-29T14:30:00Z",
                            storageConditionDeclared = "HEATED_WARMER",
                            allergensDeclared = listOf("DAIRY"),
                            pickupAddress = "Palayam, Thiruvananthapuram",
                            latitude = 8.5022,
                            longitude = 76.9522,
                            donorDropoffPossible = false,
                            state = "AVAILABLE",
                            rescueRound = 1,
                            safetyFlagCount = 0,
                            humanListingConfirmed = true,
                            additionalNotes = "[Pathway: BOTH] Hot trays.",
                            photoUrls = emptyList(),
                            createdAt = "2026-12-29T10:35:00Z"
                        ),
                        score = 0.88,
                        rescueRound = 1,
                        distanceKm = 1.8,
                        estimatedTransitMinutes = 12,
                        explanationText = "Rules-based: 1.8 km pickup, urgent window, fits capacity.",
                        factorBreakdown = mapOf(
                            "pickup_feasibility" to 0.92,
                            "urgency" to 0.86,
                            "capacity_fit" to 0.88,
                            "preference" to 0.78
                        ),
                        effectiveWeights = mapOf(
                            "pickup_feasibility" to 0.35,
                            "urgency" to 0.30,
                            "capacity_fit" to 0.25,
                            "preference" to 0.10
                        )
                    ),
                    onInspectClick = {}
                )
            }
        }
    }
}

@Preview(
    name = "PRD v2.0 Volunteer Dispatch & Timeline (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 760
)
@Preview(
    name = "PRD v2.0 Volunteer Dispatch & Timeline (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
    heightDp = 760
)
@Composable
fun VolunteerDispatchPreview() {
    val sampleTask = VolunteerTaskDto(
        taskId = "task-preview-1",
        claimId = "claim-preview-1",
        channelType = "DIRECT_VOLUNTEER",
        status = "COLLECTED",
        donationTitle = "Home-Prepared Appam & Vegetable Stew",
        portions = 16,
        claimedQuantity = 16.0,
        collectedQuantity = 16.0,
        pickupAddress = "Kowdiar, Thiruvananthapuram",
        pickupLat = 8.5241,
        pickupLon = 76.9602,
        dropoffAddress = "Karunalayam Trust, Pattom",
        dropoffLat = 8.5205,
        dropoffLon = 76.9428,
        distanceKm = 2.1,
        estimatedMinutes = 16,
        consumeBy = "2026-12-29T16:30:00Z",
        createdAt = "2026-12-29T11:00:00Z",
        acceptedAt = "2026-12-29T11:08:00Z",
        collectedAt = "2026-12-29T11:25:00Z"
    )
    FoodBridgeTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MilestoneStepper(
                    steps = listOf("Assigned", "Accepted", "Picked Up", "Delivered"),
                    completedCount = 3
                )
                VolunteerTimestampedTimelineCard(task = sampleTask)
                VolunteerTaskElevatedCard(task = sampleTask, onClick = {})
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Task-scoped access: recipient details visible only during active assignment.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Preview(
    name = "PRD v2.0 Onboarding Hero (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Preview(
    name = "PRD v2.0 Onboarding Hero (Font 1.35x)",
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
    name = "PRD v2.0 Auth Log In (Light)",
    showBackground = true,
    widthDp = 390,
    heightDp = 980
)
@Preview(
    name = "PRD v2.0 Auth Log In (Dark)",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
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
    name = "PRD v2.0 Auth Create Account",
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
