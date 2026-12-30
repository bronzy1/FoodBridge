package org.foodbridge.app.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.FoodBridgeMotion
import org.foodbridge.app.core.theme.LocalReducedMotion
import org.foodbridge.app.data.models.AIDraftExtractionDto
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.ui.components.FoodBridgeBottomBar
import org.foodbridge.app.ui.screens.admin.*
import org.foodbridge.app.ui.screens.auth.*
import org.foodbridge.app.ui.screens.donor.*
import org.foodbridge.app.ui.screens.impact.*
import org.foodbridge.app.ui.screens.recipient.*
import org.foodbridge.app.ui.screens.volunteer.*

@Composable
fun AppNavigation(navController: NavHostController = rememberNavController()) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Splash.route
    var userRole by remember { mutableStateOf(RetrofitClient.userRole) }

    // State holder for passing draft between Camera -> Draft Helper -> Confirmation
    var pendingPhotoUrl by remember { mutableStateOf("https://storage.foodbridge.in/demo/kerala-biryani.jpg") }
    var pendingNotesHint by remember { mutableStateOf("wedding banquet leftovers in warming chafers") }
    var currentExtraction by remember {
        mutableStateOf(
            AIDraftExtractionDto(
                foodName = "Vegetable Biryani & Soya Kurma",
                suggestedCategory = "COOKED_MEALS",
                suggestedVegNonVeg = "VEG",
                suggestedQuantity = 100.0,
                suggestedUnit = "PORTIONS",
                suggestedPortions = 100,
                advisoryNotes = "Warm catering tray noted. Consider insulated holding containers until pickup.",
                disclaimer = "Listing draft helper provides starting suggestions only. Human donor verification is required before publishing."
            )
        )
    }

    val handleRoleSwitch: (String) -> Unit = { newRole ->
        userRole = newRole
        FoodBridgeRepository.switchRole(newRole)
        val dest = RoleNavigationConfig.homeRouteForRole(newRole)
        navController.navigate(dest) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToNotifications: () -> Unit = {
        navController.navigate(Screen.Notifications.route)
    }

    LaunchedEffect(Unit) {
        RetrofitClient.sessionExpiredEvents.collect {
            navController.navigate(Screen.Login.createRoute(0)) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    val isFullBleedAuth = currentRoute == Screen.Splash.route ||
        currentRoute == Screen.Onboarding.route ||
        currentRoute.startsWith(Screen.Login.route)

    val authContainerColor = when {
        currentRoute == Screen.Splash.route -> Color(0xFF244C3A) // PRD Forest Green
        isFullBleedAuth -> Color(0xFFF7F5EF) // PRD Warm Ivory
        else -> MaterialTheme.colorScheme.background
    }

    Scaffold(
        containerColor = authContainerColor,
        contentWindowInsets = if (isFullBleedAuth) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        bottomBar = {
            if (RoleNavigationConfig.bottomBarRoutes.contains(currentRoute)) {
                FoodBridgeBottomBar(
                    role = userRole,
                    currentRoute = currentRoute,
                    onNavigateTo = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        val reducedMotion = LocalReducedMotion.current
        NavHost(
            navController = navController,
            startDestination = Screen.Splash.route,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { FoodBridgeMotion.enterScreen(reducedMotion) },
            exitTransition = { FoodBridgeMotion.exitScreen(reducedMotion) },
            popEnterTransition = { FoodBridgeMotion.popEnterScreen(reducedMotion) },
            popExitTransition = { FoodBridgeMotion.popExitScreen(reducedMotion) }
        ) {
            // 1. Splash
            composable(Screen.Splash.route) {
                SplashScreen(
                    onDestinationResolved = { destination ->
                        when (destination) {
                            is StartupDestination.Authenticated -> {
                                userRole = destination.role
                                val destRoute = RoleNavigationConfig.homeRouteForRole(destination.role)
                                navController.navigate(destRoute) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                }
                            }
                            is StartupDestination.VerificationPending -> {
                                userRole = destination.role
                                navController.navigate(Screen.VerificationPending.route) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                }
                            }
                            is StartupDestination.OrgRegistrationNeeded -> {
                                userRole = destination.role
                                navController.navigate(Screen.OrgRegistration.route) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                }
                            }
                            StartupDestination.VolunteerRegistrationNeeded -> {
                                userRole = "VOLUNTEER"
                                navController.navigate(Screen.VolunteerRegistration.route) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                }
                            }
                            StartupDestination.Onboarding -> {
                                navController.navigate(Screen.Onboarding.route) {
                                    popUpTo(Screen.Splash.route) { inclusive = true }
                                }
                            }
                        }
                    }
                )
            }

            // 2. Onboarding
            composable(Screen.Onboarding.route) {
                OnboardingScreen(
                    onCreateAccount = {
                        navController.navigate(Screen.Login.createRoute(tab = 1)) {
                            launchSingleTop = true
                        }
                    },
                    onLogIn = {
                        navController.navigate(Screen.Login.createRoute(tab = 0)) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            // 3. Login & Account Creation
            composable(
                route = Screen.Login.routePattern,
                arguments = listOf(
                    navArgument("tab") {
                        type = NavType.IntType
                        defaultValue = 0
                    }
                )
            ) { entry ->
                val initialTab = entry.arguments?.getInt("tab") ?: 0
                LoginScreen(
                    initialTab = initialTab,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Onboarding.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    },
                    onLoginSuccess = { role ->
                        userRole = role
                        val dest = RoleNavigationConfig.homeRouteForRole(role)
                        navController.navigate(dest) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onNeedsOrgRegistration = { role ->
                        userRole = role
                        val target = if (role.equals("VOLUNTEER", ignoreCase = true)) {
                            Screen.VolunteerRegistration.route
                        } else {
                            Screen.OrgRegistration.route
                        }
                        navController.navigate(target) {
                            popUpTo(entry.destination.id) { inclusive = true }
                        }
                    },
                    onNavigateToRegister = {
                        navController.navigate(Screen.RoleSelection.route)
                    }
                )
            }

            // 4. Role Selection
            composable(Screen.RoleSelection.route) {
                RoleSelectionScreen(
                    onRoleSelected = { selectedRole ->
                        userRole = selectedRole
                        if (RetrofitClient.sessionManager.isAuthenticated) {
                            when (selectedRole.uppercase()) {
                                "INDIVIDUAL" -> navController.navigate(Screen.DonorHome.route) {
                                    popUpTo(Screen.RoleSelection.route) { inclusive = true }
                                }
                                "INDIVIDUAL_RECIPIENT" -> navController.navigate(Screen.RecipientHome.route) {
                                    popUpTo(Screen.RoleSelection.route) { inclusive = true }
                                }
                                "VOLUNTEER" -> navController.navigate(Screen.VolunteerRegistration.route)
                                else -> navController.navigate(Screen.OrgRegistration.route)
                            }
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 5. Organization Registration
            composable(Screen.OrgRegistration.route) {
                val activeCategory = RetrofitClient.sessionManager.currentSession?.donorCategory
                    ?: if (userRole.equals("ORGANIZATION", ignoreCase = true)) "ORGANIZATION" else "BUSINESS"
                OrgRegistrationScreen(
                    role = userRole,
                    donorCategory = activeCategory,
                    onRegistered = {
                        navController.navigate(Screen.VerificationPending.route) {
                            popUpTo(Screen.OrgRegistration.route) { inclusive = true }
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 5b. Volunteer Onboarding & Vehicle Registration
            composable(Screen.VolunteerRegistration.route) {
                VolunteerRegistrationScreen(
                    onRegistered = {
                        navController.navigate(Screen.VerificationPending.route) {
                            popUpTo(Screen.VolunteerRegistration.route) { inclusive = true }
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 6. Verification Pending
            composable(Screen.VerificationPending.route) {
                VerificationPendingScreen(
                    onProceedToDashboard = {
                        val dest = RoleNavigationConfig.homeRouteForRole(userRole)
                        navController.navigate(dest) {
                            popUpTo(Screen.VerificationPending.route) { inclusive = true }
                        }
                    },
                    onBackToLogin = {
                        FoodBridgeRepository.logout()
                        navController.navigate(Screen.Login.createRoute(0)) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }

            // 7. Donor Home
            composable(Screen.DonorHome.route) {
                DonorHomeScreen(
                    onNavigateToCreate = { navController.navigate(Screen.CreateDonationCamera.route) },
                    onNavigateToDetail = { id -> navController.navigate(Screen.DonationDetail.createRoute(id)) },
                    onRoleChange = handleRoleSwitch,
                    onNavigateToNotifications = navigateToNotifications
                )
            }

            // 8. Create Donation Camera
            composable(Screen.CreateDonationCamera.route) {
                CreateDonationCameraScreen(
                    onPhotoSelected = { url, hint ->
                        pendingPhotoUrl = url
                        pendingNotesHint = hint
                        navController.navigate(Screen.AIDraftAnalysis.route)
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 9. Listing Draft Helper
            composable(Screen.AIDraftAnalysis.route) {
                AIDraftAnalysisScreen(
                    photoUrl = pendingPhotoUrl,
                    notesHint = pendingNotesHint,
                    onConfirmDraft = { ext, resolvedUrl ->
                        currentExtraction = ext
                        if (resolvedUrl.isNotBlank()) {
                            pendingPhotoUrl = resolvedUrl
                        }
                        navController.navigate(Screen.ConfirmDraft.route)
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 10. Editable Confirmation & Publish
            composable(Screen.ConfirmDraft.route) {
                ConfirmDraftScreen(
                    extraction = currentExtraction,
                    photoUrl = pendingPhotoUrl,
                    onPublished = {
                        navController.navigate(Screen.DonorHome.route) {
                            popUpTo(Screen.DonorHome.route) { inclusive = true }
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 11. Donation Detail
            composable(Screen.DonationDetail.route) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: ""
                DonationDetailScreen(donationId = id, onNavigateBack = { navController.popBackStack() })
            }

            // 12. Recipient Home
            composable(Screen.RecipientHome.route) {
                RecipientHomeScreen(
                    onNavigateToFeed = { navController.navigate(Screen.AvailableFoodFeed.route) },
                    onNavigateToClaimDetail = { id -> navController.navigate(Screen.PickupCoordination.createRoute(id)) },
                    onRoleChange = handleRoleSwitch,
                    onNavigateToNotifications = navigateToNotifications
                )
            }

            // 13. Available Food Feed
            composable(Screen.AvailableFoodFeed.route) {
                AvailableFoodFeedScreen(
                    onNavigateToOffer = { id -> navController.navigate(Screen.DonationDetailClaim.createRoute(id)) },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 14. Donation Detail Claim
            composable(Screen.DonationDetailClaim.route) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: ""
                DonationDetailClaimScreen(
                    donationId = id,
                    onNavigateToClaimQuantity = { donId -> navController.navigate(Screen.PartialClaimSelector.createRoute(donId)) },
                    onNavigateToExplanation = { donId -> navController.navigate(Screen.RankedOfferExplanation.createRoute(donId)) },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 15. Ranked Offer Explanation
            composable(Screen.RankedOfferExplanation.route) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: ""
                RankedOfferExplanationScreen(donationId = id, onNavigateBack = { navController.popBackStack() })
            }

            // 16. Partial Claim Quantity Selector
            composable(Screen.PartialClaimSelector.route) { backStackEntry ->
                val id = backStackEntry.arguments?.getString("id") ?: ""
                PartialClaimSelectorScreen(
                    donationId = id,
                    onClaimSuccess = { claimId ->
                        navController.navigate(Screen.PickupCoordination.createRoute(claimId))
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 17. Pickup Coordination
            composable(Screen.PickupCoordination.route) { backStackEntry ->
                val claimId = backStackEntry.arguments?.getString("claimId") ?: ""
                PickupCoordinationScreen(
                    claimId = claimId,
                    onNavigateToInspection = { cId -> navController.navigate(Screen.HandoverVerification.createRoute(cId)) },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 18. Handover Verification
            composable(Screen.HandoverVerification.route) { backStackEntry ->
                val claimId = backStackEntry.arguments?.getString("claimId") ?: ""
                HandoverVerificationScreen(
                    claimId = claimId,
                    onHandoverComplete = {
                        navController.navigate(Screen.RecipientHome.route) {
                            popUpTo(Screen.RecipientHome.route) { inclusive = true }
                        }
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 19. Volunteer Task Feed
            composable(Screen.VolunteerTaskFeed.route) {
                VolunteerTaskFeedScreen(
                    onNavigateToTaskDetail = { id -> navController.navigate(Screen.VolunteerAssignmentDetail.createRoute(id)) },
                    onRoleChange = handleRoleSwitch,
                    onNavigateToNotifications = navigateToNotifications
                )
            }

            // 20. Volunteer Assignment Detail
            composable(Screen.VolunteerAssignmentDetail.route) { backStackEntry ->
                val taskId = backStackEntry.arguments?.getString("taskId") ?: ""
                VolunteerAssignmentDetailScreen(taskId = taskId, onNavigateBack = { navController.popBackStack() })
            }

            // 21. Impact Dashboard
            composable(Screen.ImpactDashboard.route) {
                ImpactDashboardScreen(
                    onRoleChange = handleRoleSwitch,
                    onNavigateToNotifications = navigateToNotifications
                )
            }

            // 22. Notifications
            composable(Screen.Notifications.route) {
                NotificationsScreen(onNavigateBack = { navController.popBackStack() })
            }

            // 23. Profile & Settings
            composable(Screen.ProfileSettings.route) {
                ProfileSettingsScreen(
                    onLogout = {
                        navController.navigate(Screen.Login.createRoute(0)) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onNavigateToNotifications = navigateToNotifications,
                    onRoleChange = handleRoleSwitch
                )
            }

            // 24. Admin Dashboard
            composable(Screen.AdminDashboard.route) {
                AdminDashboardScreen(
                    onNavigateToVerifications = { navController.navigate(Screen.OrgVerificationQueue.route) },
                    onNavigateToSafety = { navController.navigate(Screen.SafetyFlagReview.route) },
                    onNavigateToAudit = { navController.navigate(Screen.AuditLog.route) },
                    onRoleChange = handleRoleSwitch,
                    onNavigateToNotifications = navigateToNotifications
                )
            }

            // 25. Organization Verification Queue
            composable(Screen.OrgVerificationQueue.route) {
                OrgVerificationQueueScreen(onNavigateBack = { navController.popBackStack() })
            }

            // 26. Safety Flag Review
            composable(Screen.SafetyFlagReview.route) {
                SafetyFlagReviewScreen(onNavigateBack = { navController.popBackStack() })
            }

            // 27. Audit Log
            composable(Screen.AuditLog.route) {
                AuditLogScreen(onNavigateBack = { navController.popBackStack() })
            }
        }
    }
}
