package org.foodbridge.app.ui.screens.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.ui.components.*

// ==========================================
// 24. ADMIN GOVERNANCE DASHBOARD
// ==========================================
@Composable
fun AdminDashboardScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateToVerifications: () -> Unit,
    onNavigateToSafety: () -> Unit,
    onNavigateToAudit: () -> Unit,
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by adminViewModel.uiState.collectAsState()
    val summary = uiState.channelSummary

    LaunchedEffect(Unit) {
        adminViewModel.loadAll()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Admin Governance",
                subtitle = RetrofitClient.currentUserName.ifEmpty { "Food Safety Authority" },
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { adminViewModel.loadAll() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh governance data", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading && uiState.auditLogs.isEmpty() && uiState.orgQueue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                StateLoadingView(message = "Loading governance queues & channel metrics...")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (uiState.isOffline) {
                    item {
                        OfflineStatusBanner(
                            message = "Offline mode: showing cached governance records.",
                            onRetry = { adminViewModel.loadAll() }
                        )
                    }
                }

                item {
                    val isDemo = RetrofitClient.sessionManager.currentSession?.isDemoOffline == true
                    if (isDemo) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Science,
                                    contentDescription = "Sample data",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Sample / Simulated Data — manual review queue demo only; no live background checks or statutory certification.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }

                item {
                    val pendingVerifyCount = uiState.orgQueue.size + uiState.volunteerQueue.size
                    val openFlagsCount = uiState.safetyFlags.count { (it["is_resolved"] as? Boolean) != true }
                    EditorialWelcomeHero(
                        eyebrow = "SAFETY & CHANNEL OVERSIGHT",
                        title = "Governance Console",
                        subtitle = "$pendingVerifyCount verification requests and $openFlagsCount open safety flags across Direct Volunteer and NGO channels.",
                        icon = Icons.Default.Shield,
                        actionText = "Review verification queue ($pendingVerifyCount)",
                        actionIcon = Icons.Default.Verified,
                        onActionClick = onNavigateToVerifications
                    )
                }

                item {
                    Text(
                        text = "Dual-Channel Pipeline Oversight",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    EditorialStatStrip(
                        stats = listOf(
                            EditorialStatItem("${summary.directVolunteer.confirmedQuantity.toInt()}", "Direct Confirmed", highlighted = true),
                            EditorialStatItem("${summary.ngoDistribution.confirmedQuantity.toInt()}", "NGO Confirmed", highlighted = true),
                            EditorialStatItem("${uiState.orgQueue.size + uiState.volunteerQueue.size}", "Pending Verify")
                        )
                    )
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Verified Network Capacity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DetailRow("Direct Volunteer Channel", "${summary.directVolunteer.allocatedQuantity.toInt()} alloc • ${summary.directVolunteer.confirmedQuantity.toInt()} delivered")
                            DetailRow("Organization / NGO Channel", "${summary.ngoDistribution.allocatedQuantity.toInt()} alloc • ${summary.ngoDistribution.confirmedQuantity.toInt()} delivered")
                            DetailRow("Approved Volunteers", "${summary.verifiedVolunteersCount} active (${summary.pendingVolunteersCount} pending)")
                            DetailRow("Approved Organizations", "${summary.verifiedNgosCount} active (${summary.pendingNgosCount} pending)")
                        }
                    }
                }

                item {
                    Text(
                        text = "Governance Queues",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Organizations & Volunteers Queue",
                        description = "Review FSSAI/Darpan credentials for orgs and ID documents for direct volunteers.",
                        badgeCount = uiState.orgQueue.size + uiState.volunteerQueue.size,
                        badgeColor = MaterialTheme.colorScheme.tertiary,
                        icon = Icons.Default.Verified,
                        onClick = onNavigateToVerifications
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Safety Flag Investigation",
                        description = "Review temperature excursions, spoilage reports, and allergen concerns.",
                        badgeCount = uiState.safetyFlags.count { (it["is_resolved"] as? Boolean) != true },
                        badgeColor = MaterialTheme.colorScheme.error,
                        icon = Icons.Default.Warning,
                        onClick = onNavigateToSafety
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Audit & Accountability Log",
                        description = "Inspect state machine transitions, allocations, and verification decisions.",
                        badgeCount = uiState.auditLogs.size,
                        badgeColor = MaterialTheme.colorScheme.primary,
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = onNavigateToAudit
                    )
                }

                item {
                    SafetyDisclaimerCard(compact = true)
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
fun AdminElevatedNavCard(
    title: String,
    description: String,
    badgeCount: Int,
    badgeColor: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(color = badgeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                Text(
                    text = "$badgeCount",
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

// ==========================================
// 25. ORGANIZATION & VOLUNTEER VERIFICATION QUEUE
// ==========================================
@Composable
fun OrgVerificationQueueScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Organizations, 1: Volunteers
    var reviewTarget by remember { mutableStateOf<Triple<Boolean, String, String>?>(null) } // isVolunteer, id, label
    var reviewerNotes by remember { mutableStateOf("") }
    var reviewDecisionApprove by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        adminViewModel.loadAll()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Verification Queue",
                subtitle = "Manual review • Logged reason required",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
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
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Every approve or reject decision requires a logged reason (FR-24). Verification reflects manual document review only — not automated background screening.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            uiState.errorMessage?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            uiState.actionMessage?.let { ok ->
                item { SemanticActionBanner(message = ok) }
            }

            item {
                EditorialSegmentedTabs(
                    options = listOf("Orgs (${uiState.orgQueue.size})", "Volunteers (${uiState.volunteerQueue.size})"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }

            if (selectedTab == 0) {
                if (uiState.orgQueue.isEmpty()) {
                    item {
                        StateEmptyView(
                            icon = Icons.Outlined.VerifiedUser,
                            title = "All Organizations Reviewed",
                            message = "No pending donor or organization verification requests."
                        )
                    }
                } else {
                    items(uiState.orgQueue, key = { it["verification_id"]?.toString() ?: it.hashCode().toString() }) { itemMap ->
                        val verifId = itemMap["verification_id"]?.toString() ?: ""
                        val orgName = itemMap["organization_name"]?.toString() ?: "Organization"
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(orgName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                DetailRow("Role / Type", "${itemMap["role_type"]} • ${itemMap["org_type"]}")
                                DetailRow("FSSAI / Darpan", itemMap["fssai_license"]?.toString() ?: itemMap["darpan_id"]?.toString() ?: "Provided")
                                DetailRow("Document", itemMap["document_type"]?.toString() ?: "Registration")
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            reviewDecisionApprove = false
                                            reviewerNotes = ""
                                            reviewTarget = Triple(false, verifId, orgName)
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Reject") }
                                    Button(
                                        onClick = {
                                            reviewDecisionApprove = true
                                            reviewerNotes = ""
                                            reviewTarget = Triple(false, verifId, orgName)
                                        },
                                        enabled = !uiState.isSubmitting,
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Approve") }
                                }
                            }
                        }
                    }
                }
            } else {
                if (uiState.volunteerQueue.isEmpty()) {
                    item {
                        StateEmptyView(
                            icon = Icons.Outlined.TwoWheeler,
                            title = "All Volunteers Reviewed",
                            message = "No pending volunteer ID applications."
                        )
                    }
                } else {
                    items(uiState.volunteerQueue, key = { it["profile_id"]?.toString() ?: it.hashCode().toString() }) { volMap ->
                        val profileId = volMap["profile_id"]?.toString() ?: ""
                        val name = volMap["full_name"]?.toString() ?: "Volunteer"
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                DetailRow("Phone", volMap["phone_number"]?.toString() ?: "N/A")
                                DetailRow("Vehicle", "${volMap["vehicle_type"]} • ${volMap["max_carrying_capacity_kg"]} kg")
                                DetailRow("Document", "${volMap["id_document_type"]}: ${volMap["id_document_url"] ?: "On file"}")
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            reviewDecisionApprove = false
                                            reviewerNotes = ""
                                            reviewTarget = Triple(true, profileId, name)
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Reject") }
                                    Button(
                                        onClick = {
                                            reviewDecisionApprove = true
                                            reviewerNotes = ""
                                            reviewTarget = Triple(true, profileId, name)
                                        },
                                        enabled = !uiState.isSubmitting,
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Approve") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reviewTarget?.let { (isVol, targetId, label) ->
        val quickReasons = if (reviewDecisionApprove) {
            if (isVol) listOf("ID document legible and matched", "Vehicle & capacity details confirmed")
            else listOf("Registration document reviewed", "FSSAI / Darpan number checked manually")
        } else {
            listOf("Document unreadable or expired", "Insufficient verification details")
        }
        val canSubmit = reviewerNotes.trim().length >= 5
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = {
                Text(
                    text = "${if (reviewDecisionApprove) "Approve" else "Reject"}: $label",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Decision cannot be submitted without a logged reason (recorded in the audit trail).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = reviewDecisionApprove,
                            onClick = { reviewDecisionApprove = true },
                            label = { Text("Approve") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = !reviewDecisionApprove,
                            onClick = { reviewDecisionApprove = false },
                            label = { Text("Reject") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        quickReasons.forEach { preset ->
                            SuggestionChip(
                                onClick = { reviewerNotes = preset },
                                label = { Text(preset, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = reviewerNotes,
                        onValueChange = { reviewerNotes = it },
                        label = { Text("Logged Reason (required, min 5 chars)") },
                        placeholder = { Text("Explain what was checked and why...") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isVol) adminViewModel.reviewVolunteer(targetId, reviewDecisionApprove, reviewerNotes)
                        else adminViewModel.reviewOrganization(targetId, reviewDecisionApprove, reviewerNotes)
                        reviewTarget = null
                    },
                    enabled = canSubmit && !uiState.isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (reviewDecisionApprove) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (reviewDecisionApprove) "Log & Approve" else "Log & Reject")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { reviewTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

// ==========================================
// 26. SAFETY & MODERATION QUEUE (FR-24)
// ==========================================
@Composable
fun SafetyFlagReviewScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var filterMode by remember { mutableIntStateOf(0) } // 0: Open, 1: Resolved, 2: All
    var flagToModerate by remember { mutableStateOf<Pair<String, String>?>(null) } // flagId, initialAction
    var moderationAction by remember { mutableStateOf("RESOLVE") }
    var resolutionNotes by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { adminViewModel.loadAll() }

    val filtered = remember(uiState.safetyFlags, filterMode) {
        uiState.safetyFlags.filter { f ->
            val resolved = (f["is_resolved"] as? Boolean) == true
            when (filterMode) {
                0 -> !resolved
                1 -> resolved
                else -> true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Safety & Moderation",
                subtitle = "Logged reason required (FR-24)",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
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
            uiState.errorMessage?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            uiState.actionMessage?.let { ok ->
                item { SemanticActionBanner(message = ok) }
            }

            item {
                EditorialSegmentedTabs(
                    options = listOf("Open", "Resolved", "All"),
                    selectedIndex = filterMode,
                    onSelect = { filterMode = it }
                )
            }

            if (filtered.isEmpty()) {
                item {
                    StateEmptyView(
                        icon = Icons.Outlined.Shield,
                        title = "No Safety Flags Here",
                        message = "All reported food quality, privacy, or conduct concerns are clear."
                    )
                }
            } else {
                items(filtered, key = { (it["id"] ?: it["flag_id"] ?: it.hashCode()).toString() }) { flag ->
                    val flagId = (flag["id"] ?: flag["flag_id"] ?: "").toString()
                    val isResolved = (flag["is_resolved"] as? Boolean) == true
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = (flag["flag_type"] ?: "SAFETY_FLAG").toString().replace('_', ' '),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                StatusBadge(if (isResolved) "DELIVERED" else "REJECTED")
                            }
                            Text(
                                text = (flag["description"] ?: "Safety report logged").toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!isResolved) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            moderationAction = "HIDE"
                                            resolutionNotes = ""
                                            flagToModerate = flagId to "HIDE"
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("Hide", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = {
                                            moderationAction = "SUSPEND"
                                            resolutionNotes = ""
                                            flagToModerate = flagId to "SUSPEND"
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Suspend", fontSize = 12.sp) }
                                    Button(
                                        onClick = {
                                            moderationAction = "RESOLVE"
                                            resolutionNotes = ""
                                            flagToModerate = flagId to "RESOLVE"
                                        },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("Resolve", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    flagToModerate?.let { (fId, _) ->
        val actionTitle = when (moderationAction) {
            "HIDE" -> "Hide Listing"
            "SUSPEND" -> "Suspend Account"
            else -> "Resolve Incident"
        }
        val canSubmit = resolutionNotes.trim().length >= 5
        AlertDialog(
            onDismissRequest = { flagToModerate = null },
            title = { Text(actionTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Select moderation action and record a mandatory audit reason (FR-24).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("HIDE" to "Hide", "SUSPEND" to "Suspend", "RESOLVE" to "Resolve").forEach { (code, label) ->
                            FilterChip(
                                selected = moderationAction == code,
                                onClick = { moderationAction = code },
                                label = { Text(label, fontSize = 11.5.sp) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = resolutionNotes,
                        onValueChange = { resolutionNotes = it },
                        label = { Text("Logged Reason (required, min 5 chars)") },
                        placeholder = { Text("Describe findings and corrective action taken...") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        adminViewModel.resolveSafetyFlag(fId, resolutionNotes, moderationAction)
                        flagToModerate = null
                    },
                    enabled = canSubmit && !uiState.isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (moderationAction == "SUSPEND") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Log & $actionTitle") }
            },
            dismissButton = {
                TextButton(
                    onClick = { flagToModerate = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

// ==========================================
// 27. AUDIT TRAIL SCREEN
// ==========================================
@Composable
fun AuditLogScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableIntStateOf(0) } // 0: All, 1: Verify, 2: Safety, 3: Moderation

    LaunchedEffect(Unit) { adminViewModel.loadAll() }

    val filtered = remember(uiState.auditLogs, query, categoryFilter) {
        uiState.auditLogs.filter { entry ->
            val actionText = (entry["action"] ?: "").toString()
            val detailText = (entry["details"] ?: "").toString()
            val matchesQuery = query.isBlank() || entry.values.any { v -> v.toString().contains(query, ignoreCase = true) }
            val matchesCat = when (categoryFilter) {
                1 -> actionText.contains("VERIF", ignoreCase = true) || actionText.contains("APPROV", ignoreCase = true) || actionText.contains("REJECT", ignoreCase = true)
                2 -> actionText.contains("SAFETY", ignoreCase = true) || actionText.contains("FLAG", ignoreCase = true)
                3 -> actionText.contains("HIDE", ignoreCase = true) || actionText.contains("SUSPEND", ignoreCase = true) || detailText.contains("[HIDE", ignoreCase = true) || detailText.contains("[SUSPEND", ignoreCase = true)
                else -> true
            }
            matchesQuery && matchesCat
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Audit Trail",
                subtitle = "Immutable action & reason log",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search action, actor, or reason...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                EditorialSegmentedTabs(
                    options = listOf("All", "Verify", "Safety", "Moderation"),
                    selectedIndex = categoryFilter,
                    onSelect = { categoryFilter = it }
                )
            }
            if (filtered.isEmpty()) {
                item {
                    StateEmptyView(
                        icon = Icons.Outlined.History,
                        title = "No Matching Audit Events",
                        message = "State transitions, verification reasons, and moderation actions appear here."
                    )
                }
            } else {
                items(filtered, key = { (it["id"] ?: it.hashCode()).toString() }) { entry ->
                    val action = (entry["action"] ?: "AUDIT_EVENT").toString()
                    val reason = (entry["reason"] ?: entry["details"] ?: entry["notes"] ?: "").toString()
                    val resource = (entry["resource_type"] ?: "").toString()
                    val timestamp = entry["timestamp"]?.toString().orEmpty()
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = action.replace('_', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (timestamp.isNotBlank()) {
                                    Text(
                                        text = TimeUtils.formatShortDisplay(timestamp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (resource.isNotBlank()) {
                                Text(
                                    text = "Target: ${resource.replace('_', ' ')}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (reason.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Logged reason: $reason",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
