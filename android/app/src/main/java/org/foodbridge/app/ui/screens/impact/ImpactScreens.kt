package org.foodbridge.app.ui.screens.impact

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.ui.components.*

// ==========================================
// 21. DELIVERED IMPACT OVERVIEW DASHBOARD (PRD v2.0 FR-25, FR-26, §20, §21)
// ==========================================
@Composable
fun ImpactDashboardScreen(
    impactViewModel: ImpactViewModel = viewModel(),
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by impactViewModel.uiState.collectAsState()
    val session by RetrofitClient.sessionManager.session.collectAsState()
    val impact = uiState.metrics
    val isSimulatedMode = (session?.isDemoOffline == true) ||
        (impact?.statusLabel?.let {
            it.contains("DEMO", ignoreCase = true) ||
                it.contains("SIMULAT", ignoreCase = true) ||
                it.contains("SAMPLE", ignoreCase = true)
        } ?: true)

    val deliveredKg = if ((impact?.deliveredKg ?: 0.0) > 0.0 || (impact?.confirmedKg ?: 0.0) > 0.0) {
        maxOf(impact?.deliveredKg ?: 0.0, impact?.confirmedKg ?: 0.0)
    } else {
        impact?.totalKgRescued ?: 0.0
    }
    val kgPerMeal = (impact?.configuredKgPerMeal ?: 0.4).takeIf { it > 0.0 } ?: 0.4
    val deliveredMealsEstimate = when {
        (impact?.confirmedMealsRescued ?: 0) > 0 -> impact?.confirmedMealsRescued ?: 0
        deliveredKg > 0.0 -> (deliveredKg / kgPerMeal).toInt()
        else -> 0
    }

    LaunchedEffect(Unit) {
        impactViewModel.loadImpact()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Impact Overview",
                subtitle = if (isSimulatedMode) "Sample / Simulated Data • Delivered Only" else "Delivered Records Only",
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { impactViewModel.loadImpact() }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh impact metrics",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isSimulatedMode) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)
                        )
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Science,
                            contentDescription = "Sample or simulated data",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Sample / Simulated Data",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "Figures shown in demo/offline mode are illustrative sample records — not live real-world rescued meal totals or verified partnerships.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            if (uiState.isOffline) {
                OfflineStatusBanner(
                    message = "Offline mode: showing cached snapshot.",
                    onRetry = { impactViewModel.loadImpact() }
                )
            }

            EditorialWelcomeHero(
                eyebrow = if (isSimulatedMode) "SIMULATED DELIVERED LEDGER" else "DELIVERED RESCUE LEDGER",
                title = "$deliveredMealsEstimate est. meals",
                subtitle = "Counts DELIVERED records only (${String.format("%.1f", deliveredKg)} kg delivered across ${impact?.completedRescuesCount ?: 0} completed handoffs).",
                icon = Icons.Default.Inventory2
            )

            EditorialStatStrip(
                stats = listOf(
                    EditorialStatItem("$deliveredMealsEstimate", "Est. Meals\n(Delivered)", highlighted = true),
                    EditorialStatItem("${String.format("%.1f", deliveredKg)} kg", "Delivered\nWeight (kg)", highlighted = true),
                    EditorialStatItem("${impact?.completedRescuesCount ?: 0}", "Delivered\nHandoffs")
                )
            )

            // Delivered vs In-Progress Breakdown
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Delivered Breakdown by Pathway",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    val completionFraction = ((impact?.claimCompletionRatePercent ?: 0.0) / 100.0)
                        .toFloat()
                        .coerceIn(0f, 1f)
                    EditorialAnimatedProgressBar(
                        progress = completionFraction,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primaryContainer
                    )
                    Text(
                        text = "Claim completion rate: ${(impact?.claimCompletionRatePercent ?: 0.0).toInt()}% • Median claim time: ${String.format("%.0f", impact?.medianClaimMinutes ?: 0.0)} min",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    DetailRow("Delivered — Direct Volunteer", "${String.format("%.1f", impact?.directVolunteerConfirmedKg ?: 0.0)} kg")
                    DetailRow("Delivered — Organization / NGO", "${String.format("%.1f", impact?.ngoConfirmedKg ?: 0.0)} kg")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "In-progress (excluded from delivered total)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DetailRow("Requested / Allocated", "${String.format("%.1f", impact?.allocatedKg ?: 0.0)} kg")
                    DetailRow("Pickup in Progress", "${String.format("%.1f", impact?.collectedKg ?: 0.0)} kg")
                    DetailRow("Expired / Cancelled Excluded", "${impact?.expiredDonationsCount ?: 0} expired • ${impact?.rejectedDonationsCount ?: 0} rejected")
                }
            }

            // Units & Estimation Method Note (FR-25)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.Calculate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Units & Estimation Method",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                    }
                    Text(
                        text = "• Primary unit: kilograms (kg) logged at handoff confirmation.\n" +
                            "• Estimated meals = delivered kg ÷ ${String.format("%.2f", kgPerMeal)} kg per meal (configured benchmark).\n" +
                            "• Only DELIVERED records are counted. Drafts, open requests, expired, and cancelled listings are excluded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            }

            // Honest SDG Alignment Card (§20, §21 — NO unvalidated CO2/emissions claims)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "UN SDG Alignment (Scope Note)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    SdgAlignmentRow(
                        code = "SDG 2",
                        title = "Zero Hunger",
                        description = "Supports local redistribution of edible surplus food to community organizations and eligible individuals."
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    SdgAlignmentRow(
                        code = "SDG 12",
                        title = "Responsible Consumption & Production",
                        description = "Helps reduce avoidable edible food waste through time-bounded listing, matching, and handoff tracking."
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    SdgAlignmentRow(
                        code = "SDG 13",
                        title = "Climate Action — Indirect relevance only",
                        description = "Reducing wasted food can indirectly lower upstream waste impacts. FoodBridge does not calculate or claim unvalidated CO₂ or emissions savings."
                    )
                }
            }

            // Honest Platform Disclaimer
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "FoodBridge coordinates listings and handoffs; it does not certify food safety or conduct guaranteed background checks. Donors and recipients remain responsible for inspecting food at handover.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        lineHeight = 17.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SdgAlignmentRow(
    code: String,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 17.sp
            )
        }
    }
}

// ==========================================
// 22. PERSISTENT NOTIFICATIONS SCREEN
// ==========================================
@Composable
fun NotificationsScreen(
    impactViewModel: ImpactViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by impactViewModel.uiState.collectAsState()
    var filterTab by remember { mutableIntStateOf(0) } // 0: All, 1: Unread, 2: Dispatches

    LaunchedEffect(Unit) {
        impactViewModel.loadNotifications()
    }

    val filteredList = remember(uiState.notifications, filterTab) {
        uiState.notifications.filter { notif ->
            when (filterTab) {
                1 -> !notif.isRead
                2 -> notif.category.contains("DISPATCH") || notif.category.contains("VOLUNTEER") || notif.category.contains("CLAIM")
                else -> true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Notifications",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false,
                actions = {
                    TextButton(onClick = { impactViewModel.markAllRead() }) {
                        Text("Mark all read", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EditorialSegmentedTabs(
                    options = listOf("All (${uiState.notifications.size})", "Unread (${uiState.notifications.count { !it.isRead }})", "Dispatches"),
                    selectedIndex = filterTab,
                    onSelect = { filterTab = it }
                )
            }

            if (filteredList.isEmpty()) {
                item {
                    StateEmptyView(
                        icon = Icons.Outlined.NotificationsNone,
                        title = "All Caught Up",
                        message = "Operational alerts, claim updates, and verification statuses appear here."
                    )
                }
            } else {
                items(filteredList, key = { it.id.ifBlank { it.timestamp + it.title } }) { notif ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (notif.id.isNotBlank() && !notif.isRead) impactViewModel.markRead(notif.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (notif.isRead) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(notif.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (!notif.isRead) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                }
                            }
                            Text(notif.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Simulated alert • ${TimeUtils.formatShortDisplay(notif.timestamp)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// 23. PROFILE, APPEARANCE & ACCESSIBILITY SETTINGS
// ==========================================
@Composable
fun ProfileSettingsScreen(
    onLogout: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onRoleChange: (String) -> Unit = {}
) {
    val session by RetrofitClient.sessionManager.session.collectAsState()
    val themeMode by RetrofitClient.sessionManager.themeMode.collectAsState()
    val reducedMotion by RetrofitClient.sessionManager.reducedMotionEnabled.collectAsState()

    var serverUrl by remember { mutableStateOf(RetrofitClient.baseUrl) }
    var isCheckingConnection by remember { mutableStateOf(false) }
    var connectionStatusText by remember { mutableStateOf<String?>(null) }
    val isOnline by FoodBridgeRepository.isBackendOnline.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Profile & Settings",
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Identity Summary
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = RetrofitClient.currentUserName.take(1).ifEmpty { "F" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = RetrofitClient.currentUserName.ifEmpty { "FoodBridge Member" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val categoryNote = session?.donorCategory?.let { " • $it" } ?: ""
                        Text(
                            text = "${RetrofitClient.userRole}$categoryNote",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (RetrofitClient.currentOrgName.isNotEmpty()) {
                            Text(
                                text = RetrofitClient.currentOrgName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Appearance & Accessibility Settings
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Display & Accessibility",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text("Color Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    EditorialSegmentedTabs(
                        options = listOf("System", "Light", "Dark"),
                        selectedIndex = when (themeMode) {
                            SessionManager.THEME_LIGHT -> 1
                            SessionManager.THEME_DARK -> 2
                            else -> 0
                        },
                        onSelect = { idx ->
                            val next = when (idx) {
                                1 -> SessionManager.THEME_LIGHT
                                2 -> SessionManager.THEME_DARK
                                else -> SessionManager.THEME_SYSTEM
                            }
                            RetrofitClient.sessionManager.setThemeMode(next)
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reduce Motion", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Minimize screen transitions & animations for visual comfort.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = reducedMotion,
                            onCheckedChange = { RetrofitClient.sessionManager.setReducedMotionEnabled(it) }
                        )
                    }
                }
            }

            // Privacy & Consent Notice (FR-13)
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Privacy & consent: exact personal addresses and phone numbers are never shown in a public directory. Individual recipient details are shared only with authorized task participants during active handoffs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        lineHeight = 17.sp
                    )
                }
            }

            // Compliance Reminder
            FoodBridgeLegalComplianceCard(
                donorCategory = session?.donorCategory ?: if (RetrofitClient.userRole == "INDIVIDUAL") "INDIVIDUAL" else "BUSINESS"
            )

            // Demo Role Switcher shown strictly inside explicit Demo Offline sessions
            if (session?.isDemoOffline == true) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Offline Sandbox Role Switcher", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "INDIVIDUAL" to "Household Donor",
                                "DONOR" to "Business Donor",
                                "RECIPIENT" to "Org Recipient",
                                "INDIVIDUAL_RECIPIENT" to "Individual Recipient",
                                "VOLUNTEER" to "Volunteer",
                                "ADMIN" to "Admin"
                            ).forEach { (role, label) ->
                                FilterChip(
                                    selected = RetrofitClient.userRole == role,
                                    onClick = {
                                        FoodBridgeRepository.switchRole(role)
                                        onRoleChange(role)
                                    },
                                    label = { Text(label, fontSize = 12.sp) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Notifications Shortcut
            EditorialOutlinedButton(
                text = "Notification History",
                icon = Icons.Default.Notifications,
                onClick = onNavigateToNotifications
            )

            // Server Endpoint Configuration
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Backend Server Connection", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isOnline) "ONLINE" else "STANDBY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                    }
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            RetrofitClient.baseUrl = it
                        },
                        label = { Text("API Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    EditorialPillButton(
                        text = "Test Live Connection",
                        isLoading = isCheckingConnection,
                        onClick = {
                            isCheckingConnection = true
                            scope.launch {
                                val ok = FoodBridgeRepository.checkBackendConnection()
                                isCheckingConnection = false
                                connectionStatusText = if (ok) "Connected to server cleanly." else "Unable to reach $serverUrl"
                            }
                        }
                    )
                    connectionStatusText?.let { status ->
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Sign Out
            EditorialOutlinedButton(
                text = "Sign Out",
                icon = Icons.AutoMirrored.Filled.Logout,
                isDestructive = true,
                onClick = {
                    FoodBridgeRepository.logout()
                    onLogout()
                }
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
