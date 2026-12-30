package org.foodbridge.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.*
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.ui.navigation.RoleNavigationConfig

// ==========================================
// 1. TOP APP BAR WITH ROLE SWITCHER & STATUS
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodBridgeTopBar(
    title: String,
    subtitle: String? = null,
    canNavigateBack: Boolean = false,
    onNavigateBack: () -> Unit = {},
    showRoleSwitcher: Boolean = true,
    currentRole: String = RetrofitClient.userRole,
    onRoleChange: ((String) -> Unit)? = null,
    onRoleSwitched: ((String) -> Unit)? = null,
    onNotificationClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    var showRoleMenu by remember { mutableStateOf(false) }
    val isOnline by FoodBridgeRepository.isBackendOnline.collectAsState()
    val notifications by FoodBridgeRepository.notifications.collectAsState()
    val session by RetrofitClient.sessionManager.session.collectAsState()
    val isDemoMode = session?.isDemoOffline ?: true
    val canSwitchRoles = showRoleSwitcher && isDemoMode

    val handleRoleSwitch: (String) -> Unit = { role ->
        FoodBridgeRepository.switchRole(role)
        onRoleChange?.invoke(role)
        onRoleSwitched?.invoke(role)
    }

    TopAppBar(
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isOnline && isDarkTheme -> DarkSuccessText
                                    isOnline -> SuccessGreen
                                    else -> MaterialTheme.colorScheme.tertiary
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    val statusText = when {
                        subtitle != null -> subtitle
                        isOnline -> "Live Server Connected"
                        isDemoMode -> "Demo Offline Mode"
                        else -> "Offline • Cached View"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (canNavigateBack) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        actions = {
            actions()

            // Notification Bell with unread counter
            if (onNotificationClick != null) {
                IconButton(onClick = onNotificationClick) {
                    BadgedBox(
                        badge = {
                            if (notifications.isNotEmpty()) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                ) {
                                    Text("${notifications.size.coerceAtMost(99)}")
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsNone,
                            contentDescription = "Notifications (${notifications.size})",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Role indicator pill (interactive dropdown only in Demo Offline mode)
            if (showRoleSwitcher) {
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { if (canSwitchRoles) showRoleMenu = true },
                        label = {
                            Text(
                                text = currentRole,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        },
                        trailingIcon = if (canSwitchRoles) {
                            {
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Change demo role",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = true,
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            borderWidth = 1.dp
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .then(
                                if (canSwitchRoles) Modifier.defaultMinSize(minHeight = 48.dp)
                                else Modifier.height(32.dp)
                            )
                            .padding(end = 8.dp)
                    )

                    if (canSwitchRoles) {
                        DropdownMenu(
                            expanded = showRoleMenu,
                            onDismissRequest = { showRoleMenu = false },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = "Demo Role Switcher",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Business Donor", fontWeight = FontWeight.Bold)
                                        Text("Biju Thomas • Azad Kitchen, Palayam", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Restaurant, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showRoleMenu = false
                                    handleRoleSwitch("DONOR")
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Individual Donor", fontWeight = FontWeight.Bold)
                                        Text("Anjali Menon • Kowdiar", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showRoleMenu = false
                                    handleRoleSwitch("INDIVIDUAL")
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Recipient", fontWeight = FontWeight.Bold)
                                        Text("Fr. Mathews • Karunalayam Trust", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.VolunteerActivism, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showRoleMenu = false
                                    handleRoleSwitch("RECIPIENT")
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Volunteer", fontWeight = FontWeight.Bold)
                                        Text("Vineeth Krishnan • Kazhakkoottam", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showRoleMenu = false
                                    handleRoleSwitch("VOLUNTEER")
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Admin", fontWeight = FontWeight.Bold)
                                        Text("Nithya Rajendran • Safety Officer", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    showRoleMenu = false
                                    handleRoleSwitch("ADMIN")
                                }
                            )
                        }
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        )
    )
}

// ==========================================
// 2. BOTTOM NAVIGATION BAR
// ==========================================
@Composable
fun FoodBridgeBottomBar(
    role: String,
    currentRoute: String,
    onNavigateTo: (String) -> Unit
) {
    val tabs = remember(role) { RoleNavigationConfig.tabsForRole(role) }

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = NavigationBarDefaults.windowInsets
        ) {
            tabs.forEach { tab ->
                val selected = RoleNavigationConfig.isRouteSelected(tab.route, currentRoute)
                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigateTo(tab.route) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}

// ==========================================
// 3. REFINED STATUS & URGENCY BADGES
// ==========================================
@Composable
fun StatusBadge(state: String, modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val successBg = if (isDark) DarkSuccessContainer else SuccessGreenContainer
    val successFg = if (isDark) DarkSuccessText else SuccessGreenText
    val infoBg = if (isDark) DarkInfoContainer else InfoBlueContainer
    val infoFg = if (isDark) DarkInfoText else InfoBlueText
    val neutralBg = if (isDark) DarkNeutralContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val neutralFg = if (isDark) DarkNeutralText else MaterialTheme.colorScheme.onSurfaceVariant

    val (bgColor, textColor, label) = when (state.uppercase().replace(' ', '_')) {
        "AVAILABLE" -> Triple(successBg, successFg, "Available")
        "REQUESTED" -> Triple(infoBg, infoFg, "Requested")
        "PARTIALLY_CLAIMED" -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            "Partially Claimed"
        )
        "CLAIMED" -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            "Fully Claimed"
        )
        "PICKUP_IN_PROGRESS", "PICKUP_ASSIGNED", "COLLECTED", "PICKUP_SCHEDULED", "IN_TRANSIT" -> Triple(
            infoBg,
            infoFg,
            when (state.uppercase().replace(' ', '_')) {
                "PICKUP_SCHEDULED" -> "Pickup Scheduled"
                "IN_TRANSIT" -> "In Transit"
                "PICKUP_IN_PROGRESS" -> "Pickup in progress"
                else -> "En Route"
            }
        )
        "DELIVERED", "DISTRIBUTED", "CONFIRMED" -> Triple(
            successBg,
            successFg,
            when (state.uppercase().replace(' ', '_')) {
                "DISTRIBUTED" -> "Distributed"
                "CONFIRMED" -> "Confirmed"
                else -> "Delivered"
            }
        )
        "FLAGGED" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Flagged")
        "REJECTED" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Flagged")
        "CANCELLED", "CANCELED" -> Triple(neutralBg, neutralFg, "Cancelled")
        "EXPIRED" -> Triple(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, "Expired")
        "DRAFT" -> Triple(neutralBg, neutralFg, "Draft")
        else -> Triple(neutralBg, neutralFg, state.replace('_', ' '))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Status: $label"
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(textColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun UrgencyBadge(hoursLeft: Double, modifier: Modifier = Modifier) {
    val isUrgent = hoursLeft < 2.0
    val text = if (hoursLeft < 1.0) {
        "Expiring in ${(hoursLeft * 60).toInt().coerceAtLeast(0)} mins"
    } else {
        val hrs = hoursLeft.toInt()
        val mins = ((hoursLeft - hrs) * 60).toInt()
        if (mins > 0) "Expires in ${hrs}h ${mins}m" else "Expires in ${hrs}h"
    }
    val containerColor = if (isUrgent) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
    val contentColor = if (isUrgent) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (isUrgent) Icons.Default.Bolt else Icons.Default.Schedule,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = text,
                color = contentColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ==========================================
// 4. METRIC & STAT CARDS
// ==========================================
@Composable
fun MetricStatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val reducedMotion = LocalReducedMotion.current
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(FoodBridgeMotion.calmTween(false, 220)) +
                            scaleIn(initialScale = 0.94f, animationSpec = FoodBridgeMotion.calmTween(false, 220))) togetherWith
                            fadeOut(FoodBridgeMotion.calmTween(false, 150))
                    }
                },
                label = "metricStatCardValue"
            ) { animatedValue ->
                Text(
                    text = animatedValue,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ==========================================
// 5. SAFETY NOTICE BANNER (Compact & Refined)
// ==========================================
@Composable
fun SafetyDisclaimerCard(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(if (compact) 12.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = "Safety notice",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Food safety notice",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
                if (!compact) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "FoodBridge does not certify food safety. Donors and recipients must inspect temperature, packaging, and timing before handoff.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

// ==========================================
// 6. EMPTY STATE COMPONENT
// ==========================================
@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    description: String = "",
    message: String = description,
    actionButtonText: String? = null,
    actionLabel: String? = actionButtonText,
    onActionClick: (() -> Unit)? = null,
    onAction: (() -> Unit)? = onActionClick,
    modifier: Modifier = Modifier
) {
    val finalDescription = if (description.isNotEmpty()) description else message
    val finalActionText = actionButtonText ?: actionLabel
    val finalAction = onActionClick ?: onAction

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = finalDescription,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (finalActionText != null && finalAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = finalAction,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(finalActionText, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ==========================================
// 7. SECTION HEADER
// ==========================================
@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionText != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// ==========================================
// 8. ALLERGEN & STORAGE PILLS
// ==========================================
@Composable
fun AllergenChip(allergen: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = allergen,
            color = MaterialTheme.colorScheme.onErrorContainer,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun StorageConditionBadge(condition: String) {
    val (icon, label) = when (condition) {
        "HEATED_WARMER" -> Pair(Icons.Default.Whatshot, "Heated Warmer >60°C")
        "REFRIGERATED" -> Pair(Icons.Default.AcUnit, "Cold Holding <4°C")
        "FROZEN" -> Pair(Icons.Default.SevereCold, "Deep Frozen <-18°C")
        else -> Pair(Icons.Default.Thermostat, "Ambient Safe Storage")
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
    }
}

// ==========================================
// 9. DETAIL ROW WITH CLEAN DIVIDER
// ==========================================
@Composable
fun DetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.6f)
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
}

// ==========================================
// 10. STANDARDIZED LOADING / EMPTY / ERROR / DIALOG STATES
// ==========================================
@Composable
fun StateLoadingView(
    message: String = "Loading...",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 3.dp,
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun StateEmptyView(
    icon: ImageVector = Icons.Default.Inbox,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    EmptyStateView(
        icon = icon,
        title = title,
        description = message,
        actionButtonText = actionLabel,
        onActionClick = onAction,
        modifier = modifier
    )
}

@Composable
fun StateErrorView(
    title: String = "Unable to load data",
    message: String,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "Try Again",
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(retryLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun OfflineStatusBanner(
    message: String = "Offline mode: showing cached read-only data.",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = "Offline",
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = "Retry",
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    dismissLabel: String = "Cancel",
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (isDestructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(confirmLabel, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(dismissLabel)
            }
        }
    )
}

// ==========================================
// FOODBRIDGE PRD v2.0 EDITORIAL COMPONENTS
// ==========================================
@Composable
fun EditorialPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            focusedElevation = 0.dp,
            hoveredElevation = 0.dp,
            disabledElevation = 0.dp
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .calmPressScale(interactionSource, enabled = enabled && !isLoading)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(text = text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun EditorialWelcomeHero(
    eyebrow: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    actionIcon: ImageVector? = Icons.Default.Add,
    onActionClick: (() -> Unit)? = null,
    badgeContent: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primary,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = eyebrow,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.76f),
                        letterSpacing = 1.05.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.semantics { heading() }
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
            )
            badgeContent?.invoke()
            if (actionText != null && onActionClick != null) {
                val ctaInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onActionClick,
                    interactionSource = ctaInteraction,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .calmPressScale(ctaInteraction)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (actionIcon != null) {
                            Icon(actionIcon, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = actionText,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditorialOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isDestructive: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val fgColor = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDestructive) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline
        ),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = fgColor),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .calmPressScale(interactionSource, enabled = enabled)
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EditorialAnimatedProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val reducedMotion = LocalReducedMotion.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = FoodBridgeMotion.calmTween(reducedMotion, 420),
        label = "editorialProgress"
    )
    LinearProgressIndicator(
        progress = { animatedProgress },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp)),
        color = color,
        trackColor = trackColor
    )
}

@Composable
fun SemanticActionBanner(
    message: String,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = if (isDark) DarkSuccessContainer else SuccessGreenContainer
    val contentColor = if (isDark) DarkSuccessText else SuccessGreenText
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                color = contentColor,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

data class EditorialStatItem(
    val value: String,
    val label: String,
    val highlighted: Boolean = false
)

@Composable
fun EditorialStatStrip(
    stats: List<EditorialStatItem>,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stats.forEachIndexed { index, item ->
                val targetInt = remember(item.value) { item.value.toIntOrNull() }
                val animatedInt by animateIntAsState(
                    targetValue = targetInt ?: 0,
                    animationSpec = FoodBridgeMotion.calmTween(reducedMotion, 420),
                    label = "statCounter_$index"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (targetInt != null) {
                        Text(
                            text = "$animatedInt",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (item.highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        AnimatedContent(
                            targetState = item.value,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    (fadeIn(FoodBridgeMotion.calmTween(false, 220)) +
                                        scaleIn(initialScale = 0.94f, animationSpec = FoodBridgeMotion.calmTween(false, 220))) togetherWith
                                        fadeOut(FoodBridgeMotion.calmTween(false, 150))
                                }
                            },
                            label = "impactMetric"
                        ) { value ->
                            Text(
                                text = value,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (item.highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
                if (index < stats.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                }
            }
        }
    }
}

@Composable
fun EditorialSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val selectedColor = if (isDark) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surface
                }
                Surface(
                    onClick = { onSelect(idx) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) selectedColor else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    shadowElevation = if (selected) 0.5.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(lineHeight = 16.sp),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MilestoneStepper(
    steps: List<String>,
    completedCount: Int,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { idx, label ->
            val isCompleted = idx < completedCount
            val isCurrent = idx == completedCount
            val circleColor by animateColorAsState(
                targetValue = when {
                    isCompleted -> MaterialTheme.colorScheme.primary
                    isCurrent -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
                animationSpec = FoodBridgeMotion.calmTween(reducedMotion, 260),
                label = "stepColor_$idx"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(circleColor)
                        .border(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = if (isCompleted || isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "$label completed",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isCompleted || isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCompleted || isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FoodBridgeLegalComplianceCard(
    donorCategory: String,
    modifier: Modifier = Modifier
) {
    val isIndividual = donorCategory.equals("INDIVIDUAL", ignoreCase = true)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = "Regulatory notice",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = if (isIndividual) "Platform Onboarding vs. Statutory Law" else "FSSAI & IFSA Statutory Notice",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isIndividual) {
                        "Individuals may register and donate food on FoodBridge without uploading an FSSAI licence number. This app-level rule does not grant statutory legal exemption under the Indian Food Safety & Standards Act — commercial or home-business food operations must hold valid FSSAI registration."
                    } else {
                        "Restaurants, caterers, food-donating organizations, and Surplus Food Distribution Organizations (SFDOs) in India are regulated under FSSAI Surplus Food Regulations and IFSA guidelines and must supply a valid 14-digit FSSAI Licence/Registration number."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ==========================================
// PRD v2.0 REUSABLE COMPONENTS (§9, §10, §14, §20)
// ==========================================

/**
 * Honest FR-26 badge/banner marking demo, sample, or simulated records.
 * Never obscures content and communicates state via icon + text (not color alone).
 */
@Composable
fun SimulatedDataNotice(
    text: String = "Sample / Simulated data — for prototype demonstration only.",
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .semantics(mergeDescendants = true) {
                contentDescription = "Simulated data notice: $text"
            },
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(if (compact) 6.dp else 10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 4.dp else 9.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(if (compact) 13.dp else 16.dp)
            )
            Spacer(modifier = Modifier.width(if (compact) 5.dp else 8.dp))
            Text(
                text = text,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                fontWeight = if (compact) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

/**
 * Dual recipient pathway indicator (FR-10..FR-13):
 * Organization, Individual, or Both pathways.
 * Uses icon + text label and adapts cleanly across Light and Dark themes.
 */
@Composable
fun PathwayChip(
    pathway: String,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val normalized = pathway.trim().uppercase().replace(' ', '_')
    val (label, icon, bg, fg) = when (normalized) {
        "ORGANIZATION", "ORG", "NGO", "SHELTER" -> TriplePlus(
            label = "Organization",
            icon = Icons.Outlined.Groups,
            bg = MaterialTheme.colorScheme.primaryContainer,
            fg = MaterialTheme.colorScheme.onPrimaryContainer
        )
        "INDIVIDUAL", "DIRECT_INDIVIDUAL", "HOUSEHOLD", "PERSON" -> TriplePlus(
            label = "Individual",
            icon = Icons.Outlined.Person,
            bg = MaterialTheme.colorScheme.secondaryContainer,
            fg = MaterialTheme.colorScheme.onSecondaryContainer
        )
        "BOTH", "ALL", "ORGANIZATION_AND_INDIVIDUAL" -> TriplePlus(
            label = "Both pathways",
            icon = Icons.Outlined.TaskAlt,
            bg = if (isDark) DarkInfoContainer else InfoBlueContainer,
            fg = if (isDark) DarkInfoText else InfoBlueText
        )
        else -> TriplePlus(
            label = pathway.replace('_', ' ').replaceFirstChar { it.uppercase() },
            icon = Icons.Outlined.Groups,
            bg = if (isDark) DarkNeutralContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            fg = if (isDark) DarkNeutralText else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Recipient pathway: $label"
        },
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class TriplePlus(
    val label: String,
    val icon: ImageVector,
    val bg: Color,
    val fg: Color
)

/**
 * Transparent deterministic match breakdown card (§9, FR-15, §20).
 * Explicitly labeled "Rules-based match" — never claims to be AI.
 */
@Composable
fun MatchExplanationCard(
    score: Int,
    breakdown: Map<String, Number> = emptyMap(),
    reasons: List<String> = emptyList(),
    modifier: Modifier = Modifier,
    title: String = "Suggested match",
    methodLabel: String = "Rules-based match",
    maxScore: Int = 100
) {
    val safeMax = maxScore.coerceAtLeast(1)
    val clampedScore = score.coerceIn(0, safeMax)
    val fraction = clampedScore.toFloat() / safeMax.toFloat()
    val safeMethodLabel = if (Regex("\\bAI\\b", RegexOption.IGNORE_CASE).containsMatchIn(methodLabel)) {
        "Rules-based match"
    } else {
        methodLabel
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Rule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = safeMethodLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$clampedScore/$safeMax",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Score",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            EditorialAnimatedProgressBar(
                progress = fraction,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )

            if (breakdown.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    breakdown.forEach { (factor, rawValue) ->
                        val numeric = rawValue.toDouble()
                        val displayValue = if ((rawValue is Double || rawValue is Float) && numeric in 0.0..1.0) {
                            "${(numeric * 100).toInt()}%"
                        } else {
                            "${numeric.toInt()} pts"
                        }
                        val rowProgress = if ((rawValue is Double || rawValue is Float) && numeric in 0.0..1.0) {
                            numeric.toFloat()
                        } else {
                            (numeric / safeMax.toDouble()).toFloat().coerceIn(0f, 1f)
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = factor,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = displayValue,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            EditorialAnimatedProgressBar(
                                progress = rowProgress,
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.height(4.dp)
                            )
                        }
                    }
                }
            }

            if (reasons.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    reasons.forEach { reason ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * FR-07 Lifecycle status chip with icon + text (never color alone).
 * Covers Draft, Available, Requested, Confirmed, Pickup in progress,
 * Delivered, Expired, Cancelled, and Flagged across Light and Dark themes.
 */
@Composable
fun LifecycleStatusChip(
    status: String,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val successBg = if (isDark) DarkSuccessContainer else SuccessGreenContainer
    val successFg = if (isDark) DarkSuccessText else SuccessGreenText
    val infoBg = if (isDark) DarkInfoContainer else InfoBlueContainer
    val infoFg = if (isDark) DarkInfoText else InfoBlueText
    val neutralBg = if (isDark) DarkNeutralContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val neutralFg = if (isDark) DarkNeutralText else MaterialTheme.colorScheme.onSurfaceVariant

    val normalized = status.trim().uppercase().replace(' ', '_').replace('-', '_')
    val spec = when (normalized) {
        "DRAFT" -> TriplePlus("Draft", Icons.Outlined.EditNote, neutralBg, neutralFg)
        "AVAILABLE" -> TriplePlus("Available", Icons.Outlined.CheckCircle, successBg, successFg)
        "REQUESTED", "PENDING" -> TriplePlus("Requested", Icons.Outlined.PendingActions, infoBg, infoFg)
        "CONFIRMED", "CLAIMED" -> TriplePlus("Confirmed", Icons.Outlined.TaskAlt, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        "PICKUP_IN_PROGRESS", "PICKUP_ASSIGNED", "PICKUP_SCHEDULED", "COLLECTED", "IN_TRANSIT" -> TriplePlus(
            "Pickup in progress",
            Icons.Outlined.LocalShipping,
            infoBg,
            infoFg
        )
        "DELIVERED", "DISTRIBUTED" -> TriplePlus("Delivered", Icons.Outlined.Verified, successBg, successFg)
        "EXPIRED" -> TriplePlus(
            "Expired",
            Icons.Outlined.Schedule,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        "CANCELLED", "CANCELED" -> TriplePlus("Cancelled", Icons.Outlined.Cancel, neutralBg, neutralFg)
        "FLAGGED", "REJECTED" -> TriplePlus(
            "Flagged",
            Icons.Outlined.Flag,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> TriplePlus(
            status.replace('_', ' ').replaceFirstChar { it.uppercase() },
            Icons.Outlined.Info,
            neutralBg,
            neutralFg
        )
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Listing status: ${spec.label}"
        },
        color = spec.bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelSmall,
                color = spec.fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * FR-13 exact-address and contact masking notice.
 * Reassures donors and individual recipients that exact details remain private until confirmed.
 */
@Composable
fun PrivacyMaskBanner(
    message: String = "Exact address and contact details remain hidden until a claim or task is confirmed. No public individual directory is shown.",
    modifier: Modifier = Modifier,
    title: String = "Privacy protected"
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$title: $message"
            },
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
