package org.foodbridge.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeliveryDining
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Shield
import androidx.compose.ui.graphics.vector.ImageVector

data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

object RoleNavigationConfig {
    fun homeRouteForRole(role: String): String = when (role.uppercase()) {
        "DONOR", "INDIVIDUAL" -> Screen.DonorHome.route
        "RECIPIENT", "INDIVIDUAL_RECIPIENT" -> Screen.RecipientHome.route
        "VOLUNTEER" -> Screen.VolunteerTaskFeed.route
        "ADMIN" -> Screen.AdminDashboard.route
        else -> Screen.DonorHome.route
    }

    fun tabsForRole(role: String): List<BottomNavTab> = when (role.uppercase()) {
        "INDIVIDUAL" -> listOf(
            BottomNavTab(Screen.DonorHome.route, "Home", Icons.Default.Home),
            BottomNavTab(Screen.CreateDonationCamera.route, "Donate", Icons.Default.AddCircleOutline),
            BottomNavTab(Screen.ImpactDashboard.route, "Activity", Icons.Default.History),
            BottomNavTab(Screen.ProfileSettings.route, "Profile", Icons.Default.AccountCircle)
        )
        "DONOR" -> listOf(
            BottomNavTab(Screen.DonorHome.route, "Home", Icons.Default.Home),
            BottomNavTab(Screen.CreateDonationCamera.route, "Donate", Icons.Default.AddCircleOutline),
            BottomNavTab(Screen.ImpactDashboard.route, "Activity", Icons.Default.History),
            BottomNavTab(Screen.ProfileSettings.route, "Profile", Icons.Default.AccountCircle)
        )
        "RECIPIENT", "INDIVIDUAL_RECIPIENT" -> listOf(
            BottomNavTab(Screen.RecipientHome.route, "Home", Icons.Default.Home),
            BottomNavTab(Screen.AvailableFoodFeed.route, "Discover", Icons.Default.Restaurant),
            BottomNavTab(Screen.ImpactDashboard.route, "Activity", Icons.Default.History),
            BottomNavTab(Screen.ProfileSettings.route, "Profile", Icons.Default.AccountCircle)
        )
        "VOLUNTEER" -> listOf(
            BottomNavTab(Screen.VolunteerTaskFeed.route, "Home", Icons.Default.DeliveryDining),
            BottomNavTab(Screen.ImpactDashboard.route, "Activity", Icons.Default.History),
            BottomNavTab(Screen.ProfileSettings.route, "Profile", Icons.Default.AccountCircle)
        )
        "ADMIN" -> listOf(
            BottomNavTab(Screen.AdminDashboard.route, "Console", Icons.Default.AdminPanelSettings),
            BottomNavTab(Screen.OrgVerificationQueue.route, "Verify", Icons.Default.Checklist),
            BottomNavTab(Screen.SafetyFlagReview.route, "Safety", Icons.Default.Shield),
            BottomNavTab(Screen.AuditLog.route, "Audit", Icons.Default.History),
            BottomNavTab(Screen.ProfileSettings.route, "Profile", Icons.Default.AccountCircle)
        )
        else -> tabsForRole("DONOR")
    }

    val bottomBarRoutes: Set<String> = setOf(
        Screen.DonorHome.route,
        Screen.RecipientHome.route,
        Screen.AvailableFoodFeed.route,
        Screen.VolunteerTaskFeed.route,
        Screen.AdminDashboard.route,
        Screen.OrgVerificationQueue.route,
        Screen.SafetyFlagReview.route,
        Screen.AuditLog.route,
        Screen.ImpactDashboard.route,
        Screen.ProfileSettings.route
    )

    fun isRouteSelected(tabRoute: String, currentRoute: String): Boolean {
        if (currentRoute == tabRoute) return true
        return when (tabRoute) {
            Screen.DonorHome.route -> currentRoute.startsWith("donation_detail/")
            Screen.AvailableFoodFeed.route -> currentRoute.startsWith("donation_detail_claim/") ||
                currentRoute.startsWith("ranked_offer_explanation/") ||
                currentRoute.startsWith("partial_claim_selector/")
            Screen.RecipientHome.route -> currentRoute.startsWith("pickup_coordination/") ||
                currentRoute.startsWith("handover_verification/")
            Screen.VolunteerTaskFeed.route -> currentRoute.startsWith("volunteer_assignment_detail/")
            else -> false
        }
    }
}

sealed class Screen(val route: String, val title: String = "") {
    // 1-6: Authentication & Onboarding
    object Splash : Screen("splash", "FoodBridge")
    object Onboarding : Screen("onboarding", "Welcome")
    object Login : Screen("login", "Sign In") {
        const val routePattern = "login?tab={tab}"
        fun createRoute(tab: Int = 0) = "login?tab=$tab"
    }
    object RoleSelection : Screen("role_selection", "Choose Your Role")
    object OrgRegistration : Screen("org_registration", "Register Organization")
    object VolunteerRegistration : Screen("volunteer_registration", "Volunteer Onboarding")
    object VerificationPending : Screen("verification_pending", "Verification Status")

    // 7-11: Donor Flow
    object DonorHome : Screen("donor_home", "Donor Dashboard")
    object CreateDonationCamera : Screen("create_donation_camera", "Capture Food Photo")
    object AIDraftAnalysis : Screen("ai_draft_analysis", "Listing Draft Helper")
    object ConfirmDraft : Screen("confirm_draft", "Verify & Publish")
    object DonationDetail : Screen("donation_detail/{id}", "Donation Details") {
        fun createRoute(id: String) = "donation_detail/$id"
    }

    // 12-18: Recipient Flow
    object RecipientHome : Screen("recipient_home", "Recipient Dashboard")
    object AvailableFoodFeed : Screen("available_food_feed", "Available Food")
    object DonationDetailClaim : Screen("donation_detail_claim/{id}", "Review & Claim") {
        fun createRoute(id: String) = "donation_detail_claim/$id"
    }
    object RankedOfferExplanation : Screen("ranked_offer_explanation/{id}", "Match Explanation") {
        fun createRoute(id: String) = "ranked_offer_explanation/$id"
    }
    object PartialClaimSelector : Screen("partial_claim_selector/{id}", "Claim Quantity") {
        fun createRoute(id: String) = "partial_claim_selector/$id"
    }
    object PickupCoordination : Screen("pickup_coordination/{claimId}", "Coordinate Pickup") {
        fun createRoute(claimId: String) = "pickup_coordination/$claimId"
    }
    object HandoverVerification : Screen("handover_verification/{claimId}", "Handoff Confirmation") {
        fun createRoute(claimId: String) = "handover_verification/$claimId"
    }

    // 19-20: Volunteer Flow
    object VolunteerTaskFeed : Screen("volunteer_task_feed", "Transport Tasks")
    object VolunteerAssignmentDetail : Screen("volunteer_assignment_detail/{taskId}", "Task Assignment") {
        fun createRoute(taskId: String) = "volunteer_assignment_detail/$taskId"
    }

    // 21-23: Shared Common Screens
    object ImpactDashboard : Screen("impact_dashboard", "Activity & Impact")
    object Notifications : Screen("notifications", "Notifications")
    object ProfileSettings : Screen("profile_settings", "Settings")

    // 24-27: Admin Flow
    object AdminDashboard : Screen("admin_dashboard", "Admin Console")
    object OrgVerificationQueue : Screen("org_verification_queue", "Verification Queue")
    object SafetyFlagReview : Screen("safety_flag_review", "Safety Flag Review")
    object AuditLog : Screen("audit_log", "Audit Trail")
}
