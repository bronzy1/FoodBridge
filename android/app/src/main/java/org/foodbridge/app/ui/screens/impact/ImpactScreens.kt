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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.theme.*
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.ui.components.*

// ==========================================
// 21. CONFIRMED IMPACT ANALYTICS DASHBOARD
// ==========================================
@Composable
fun ImpactDashboardScreen(
    impactViewModel: ImpactViewModel = viewModel(),
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by impactViewModel.uiState.collectAsState()
    val impact = uiState.metrics

    LaunchedEffect(Unit) {
        impactViewModel.loadImpact()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Verified Impact",
                subtitle = "Confirmed Deliveries Only",
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { impactViewModel.loadImpact() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh impact metrics", tint = MaterialTheme.colorScheme.primary)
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
            if (uiState.isOffline) {
                OfflineStatusBanner(
                    message = "Offline mode: showing cached impact snapshot.",
                    onRetry = { impactViewModel.loadImpact() }
                )
            }

            EditorialWelcomeHero(
                eyebrow = "CONFIRMED RESCUE LEDGER",
                title = "${impact?.estimatedMealsRescued ?: 0} Meals Confirmed",
                subtitle = "${impact?.statusLabel ?: "KERALA NETWORK"} • Only verified handovers & confirmed distributions are counted in completed impact.",
                icon = Icons.Default.Verified
            )

            EditorialStatStrip(
                stats = listOf(
                    EditorialStatItem("${impact?.estimatedMealsRescued ?: 0}", "Confirmed Meals", highlighted = true),
                    EditorialStatItem("${String.format("%.1f", impact?.totalKgRescued ?: 0.0)} kg", "Verified kg", highlighted = true),
                    EditorialStatItem("${(impact?.claimCompletionRatePercent ?: 0.0).toInt()}%", "Completed")
                )
            )

            // Dual-Channel Confirmed Breakdown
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
                        text = "Dual-Channel & Pipeline Breakdown",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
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
                    Spacer(modifier = Modifier.height(4.dp))
                    DetailRow("Direct Volunteer Confirmed", "${String.format("%.1f", impact?.directVolunteerConfirmedKg ?: 0.0)} kg")
                    DetailRow("NGO Channel Confirmed", "${String.format("%.1f", impact?.ngoConfirmedKg ?: 0.0)} kg")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    DetailRow("Allocated (Claimed)", "${String.format("%.1f", impact?.allocatedKg ?: 0.0)} kg")
                    DetailRow("Collected in Transit", "${String.format("%.1f", impact?.collectedKg ?: 0.0)} kg")
                    DetailRow("Delivered (Awaiting Confirm)", "${String.format("%.1f", impact?.deliveredKg ?: 0.0)} kg")
                    DetailRow("Conversion Benchmark", "${impact?.configuredKgPerMeal ?: 0.4} kg / meal (Estimate)")
                }
            }

            SafetyDisclaimerCard(compact = true)
            Spacer(modifier = Modifier.height(24.dp))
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
                                text = "${notif.badge} • ${TimeUtils.formatShortDisplay(notif.timestamp)}",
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
                                "INDIVIDUAL" to "Household",
                                "DONOR" to "Business",
                                "RECIPIENT" to "NGO / Shelter",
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
                            color = if (isOnline) SuccessGreen else MaterialTheme.colorScheme.tertiary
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
                                connectionStatusText = if (ok) "Connected to FastAPI server cleanly." else "Unable to reach $serverUrl"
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
