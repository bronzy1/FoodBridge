package org.foodbridge.app.ui.screens.donor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.*
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.models.AIDraftExtractionDto
import org.foodbridge.app.data.models.DonationDto
import org.foodbridge.app.data.repository.FoodBridgeRepository
import org.foodbridge.app.ui.components.*
import java.io.File

// ==========================================
// 7. DONOR HOME DASHBOARD
// ==========================================
private fun extractPathwayFromNotes(notes: String?): String = when {
    notes.isNullOrBlank() -> "BOTH"
    notes.contains("[Pathway: INDIVIDUAL]", ignoreCase = true) -> "INDIVIDUAL"
    notes.contains("[Pathway: ORGANIZATION]", ignoreCase = true) -> "ORGANIZATION"
    else -> "BOTH"
}

private fun pathwayDisplayLabel(code: String): String = when (code.uppercase()) {
    "ORGANIZATION" -> "Organizations"
    "INDIVIDUAL" -> "Individuals"
    else -> "Both (Org + Individual)"
}

@Composable
fun DonorHomeScreen(
    donorViewModel: DonorViewModel = viewModel(),
    onNavigateToCreate: () -> Unit,
    onNavigateToDetail: (String) -> Unit,
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by donorViewModel.uiState.collectAsState()
    val isIndividual = RetrofitClient.userRole.equals("INDIVIDUAL", ignoreCase = true)
    val allDonations = uiState.donations
    val impact = uiState.impactMetrics
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Active, 1: Completed, 2: All
    var searchQuery by remember { mutableStateOf("") }
    var donationToCancel by remember { mutableStateOf<DonationDto?>(null) }
    var cancelReason by remember(isIndividual) {
        mutableStateOf(if (isIndividual) "Shared with neighbors / family" else "Consumed by restaurant staff")
    }

    LaunchedEffect(Unit) {
        donorViewModel.loadDashboard()
    }

    val filteredDonations = remember(allDonations, selectedTab, searchQuery) {
        allDonations.filter { don ->
            val matchesTab = when (selectedTab) {
                0 -> don.state == "AVAILABLE" || don.state == "PARTIALLY_CLAIMED" || don.state == "DRAFT"
                1 -> don.state == "CLAIMED" || don.state == "DELIVERED"
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                    don.title.contains(searchQuery, ignoreCase = true) ||
                    don.foodCategory.contains(searchQuery, ignoreCase = true) ||
                    don.foodSourceDisplayLabel().contains(searchQuery, ignoreCase = true)
            matchesTab && matchesSearch
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = if (isIndividual) "Home Food Sharing" else "Donor Portal",
                subtitle = if (isIndividual) {
                    "${RetrofitClient.currentUserName.ifEmpty { "Personal Account" }} • Household Donor"
                } else {
                    RetrofitClient.currentOrgName.ifEmpty { "Surplus Rescue Dashboard" }
                },
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { donorViewModel.loadDashboard(isRefresh = true) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh listings", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onNavigateToCreate) {
                        Icon(Icons.Default.Add, contentDescription = "Donate Food", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isLoading && allDonations.isEmpty()) {
                StateLoadingView(message = "Loading your surplus listings...")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (uiState.isOffline) {
                        item {
                            OfflineStatusBanner(
                                message = "Offline mode: showing cached listings.",
                                onRetry = { donorViewModel.loadDashboard(isRefresh = true) }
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
                                        text = "Sample / Simulated Data — demo listings only.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    uiState.errorMessage?.let { err ->
                        item {
                            StateErrorView(
                                title = "Unable to sync listings",
                                message = err,
                                onRetry = { donorViewModel.loadDashboard(isRefresh = true) }
                            )
                        }
                    }

                    uiState.actionMessage?.let { msg ->
                        item {
                            SemanticActionBanner(
                                message = msg,
                                onDismiss = { donorViewModel.clearMessages() }
                            )
                        }
                    }

                    // Prominent welcome panel and primary action via shared editorial hero.
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val displayName = if (isIndividual) {
                                RetrofitClient.currentUserName.ifEmpty { "Neighbor" }
                            } else {
                                RetrofitClient.currentOrgName.ifEmpty { "Kitchen Partner" }
                            }
                            EditorialWelcomeHero(
                                eyebrow = if (isIndividual) "COMMUNITY FOOD SHARING" else "SURPLUS RESCUE PARTNER",
                                title = "Hello, $displayName",
                                subtitle = if (isIndividual) {
                                    "Share extra meals safely with nearby volunteers and shelters."
                                } else {
                                    "Offer inspected portions to verified volunteers and local shelters."
                                },
                                icon = Icons.Default.VolunteerActivism,
                                actionText = if (isIndividual) "Donate surplus food" else "List surplus food",
                                actionIcon = Icons.Default.Add,
                                onActionClick = onNavigateToCreate
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            EditorialStatStrip(
                                stats = listOf(
                                    EditorialStatItem(
                                        value = "${impact?.totalKgRescued ?: 0.0} kg",
                                        label = "Food Rescued",
                                        highlighted = true
                                    ),
                                    EditorialStatItem(
                                        value = "${impact?.estimatedMealsRescued ?: 0}",
                                        label = "Meals Served",
                                        highlighted = true
                                    ),
                                    EditorialStatItem(
                                        value = "${allDonations.count { it.state == "AVAILABLE" || it.state == "PARTIALLY_CLAIMED" }}",
                                        label = "Active Offers"
                                    )
                                )
                            )
                        }
                    }

                    // Safety Assurance Callout
                    item {
                        SafetyDisclaimerCard(compact = true)
                    }

                    // Search Bar
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search your surplus listings...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }

                    // Editorial Filter Tabs
                    item {
                        EditorialSegmentedTabs(
                            options = listOf(
                                "Active (${allDonations.count { it.state == "AVAILABLE" || it.state == "PARTIALLY_CLAIMED" || it.state == "DRAFT" }})",
                                "Completed (${allDonations.count { it.state == "CLAIMED" || it.state == "DELIVERED" }})",
                                "All (${allDonations.size})"
                            ),
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it }
                        )
                    }

                    // Listing Cards or Empty State
                    if (filteredDonations.isEmpty()) {
                        item {
                            StateEmptyView(
                                icon = if (isIndividual) Icons.Default.Home else Icons.Default.Restaurant,
                                title = if (selectedTab == 0) {
                                    if (isIndividual) "No Active Home Donations" else "No Active Surplus Listings"
                                } else "No Donations Found",
                                message = if (selectedTab == 0) {
                                    if (isIndividual)
                                        "Share extra homemade meals or unopened packaged food directly from home. Tap '+ Donate Food' to begin."
                                    else
                                        "You have no excess food currently listed. Tap '+ List Surplus Food' to offer safe surplus portions to verified shelters."
                                } else {
                                    "No donations matching your search criteria."
                                },
                                actionLabel = if (selectedTab == 0) (if (isIndividual) "Donate Food" else "List Surplus Food") else null,
                                onAction = if (selectedTab == 0) onNavigateToCreate else null
                            )
                        }
                    } else {
                        items(filteredDonations, key = { it.id }) { donation ->
                            DonorDonationCard(
                                donation = donation,
                                onViewDetail = { onNavigateToDetail(donation.id) },
                                onCancel = { donationToCancel = donation }
                            )
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(60.dp))
                    }
                }
            }
        }
    }

    // Cancel Confirmation Dialog
    donationToCancel?.let { don ->
        AlertDialog(
            onDismissRequest = { donationToCancel = null },
            title = { Text("Cancel Surplus Listing?", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Cancelling will remove '${don.title}' from the active rescue feed for shelters.")
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Reason for cancellation:", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    val cancelOptions = if (isIndividual) {
                        listOf("Shared with neighbors / family", "Food storage / quality concern", "Entered wrong quantity")
                    } else {
                        listOf("Consumed by restaurant staff", "Temperature holding issue", "Incorrect quantity entered")
                    }
                    cancelOptions.forEach { r ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { cancelReason = r }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = cancelReason == r, onClick = { cancelReason = r })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(r, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        donorViewModel.cancelDonation(don.id, cancelReason)
                        donationToCancel = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Confirm Cancellation")
                }
            },
            dismissButton = {
                TextButton(onClick = { donationToCancel = null }) {
                    Text("Keep Active")
                }
            }
        )
    }
}

@Composable
private fun DonorDonationCard(
    donation: DonationDto,
    onViewDetail: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onViewDetail() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Status & Portion Counter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(donation.state)
                UrgencyBadge(hoursLeft = TimeUtils.hoursRemainingFromNow(donation.consumeByTimestamp))
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Food Title & Dietary
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (donation.vegNonVeg == "VEG") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = donation.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${donation.foodCategory.replace("_", " ")} • Prepared: ${donation.preparationTimestamp.take(16).replace("T", " ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Portion Progress Bar
            val total = donation.totalQuantity.toFloat()
            val claimed = donation.claimedQuantity.toFloat()
            val progress = if (total > 0) claimed / total else 0f

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Claimed: ${claimed.toInt()} of ${total.toInt()} ${donation.unit}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${donation.availableQuantity.toInt()} available",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (donation.availableQuantity > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                EditorialAnimatedProgressBar(
                    progress = progress,
                    modifier = Modifier.height(8.dp),
                    color = if (progress >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Storage, Source & Allergens
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StorageConditionBadge(donation.storageConditionDeclared)
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = donation.foodSourceDisplayLabel(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = pathwayDisplayLabel(extractPathwayFromNotes(donation.additionalNotes)),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                if (donation.allergensDeclared.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        donation.allergensDeclared.take(2).forEach {
                            AllergenChip(it)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pickup: ${donation.pickupAddress}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row {
                    if (donation.state == "AVAILABLE" || donation.state == "PARTIALLY_CLAIMED") {
                        TextButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Cancel", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    TextButton(
                        onClick = onViewDetail,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("View Details", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

// ==========================================
// 8. CREATE DONATION PHOTO & DRAFT HELPER
// ==========================================
enum class CameraCaptureMode {
    PERMISSION_REQUIRED,
    LIVE_PREVIEW,
    CAPTURED_IMAGE,
    CAMERA_UNAVAILABLE
}

data class FoodSamplePreset(
    val title: String,
    val notesHint: String,
    val samplePhotoUrl: String
)

@Composable
fun CreateDonationCameraScreen(
    onPhotoSelected: (String, String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var capturedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isCapturing by remember { mutableStateOf(false) }

    var notesHint by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableIntStateOf(0) }

    val presets = remember {
        listOf(
            FoodSamplePreset(
                title = "Vegetable Biryani & Soya Kurma",
                notesHint = "Hot catering tray with 100 portions of Malabar vegetable biryani and soya chunks kurma in stainless steel warming trays",
                samplePhotoUrl = "https://storage.foodbridge.in/demo/kerala-biryani.jpg"
            ),
            FoodSamplePreset(
                title = "Kerala Sadhya Surplus",
                notesHint = "Grand feast surplus: boiled rice, sambar, aviyal, thoran, and parippu curry from wedding banquet",
                samplePhotoUrl = "https://storage.foodbridge.in/demo/sadhya.jpg"
            ),
            FoodSamplePreset(
                title = "Bakery Buns & Whole Wheat Loaves",
                notesHint = "Fresh morning bake: 50 packs of sandwich loaves and sweet buns, sealed in food-grade bags",
                samplePhotoUrl = "https://storage.foodbridge.in/demo/bakery-buns.jpg"
            ),
            FoodSamplePreset(
                title = "Chicken Curry & Malabar Porotta",
                notesHint = "Commercial restaurant batch: chicken curry and layered Kerala porottas held in hot warmers",
                samplePhotoUrl = "https://storage.foodbridge.in/demo/parotta-kurma.jpg"
            )
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraError = "Camera permission denied. You can choose a photo from your gallery or use a sample menu below."
        } else {
            cameraError = null
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            capturedPhotoUri = uri
            cameraError = null
        }
    }

    val captureMode = when {
        capturedPhotoUri != null -> CameraCaptureMode.CAPTURED_IMAGE
        cameraError != null && !hasCameraPermission -> CameraCaptureMode.CAMERA_UNAVAILABLE
        !hasCameraPermission -> CameraCaptureMode.PERMISSION_REQUIRED
        cameraError != null -> CameraCaptureMode.CAMERA_UNAVAILABLE
        else -> CameraCaptureMode.LIVE_PREVIEW
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Capture Food Photo",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Listing Draft Helper",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Attach a photo of the food container or pick a menu template to pre-fill your human-verified donation form.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // CameraX Viewfinder / Captured Preview / Permission Rationale Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.inverseSurface),
                contentAlignment = Alignment.Center
            ) {
                when (captureMode) {
                    CameraCaptureMode.LIVE_PREVIEW -> {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    scaleType = PreviewView.ScaleType.FILL_CENTER
                                }
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    try {
                                        val cameraProvider = cameraProviderFuture.get()
                                        val preview = Preview.Builder().build().also {
                                            it.setSurfaceProvider(previewView.surfaceProvider)
                                        }
                                        val capture = ImageCapture.Builder()
                                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                            .build()
                                        imageCapture = capture
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            capture
                                        )
                                    } catch (e: Exception) {
                                        cameraError = "Camera hardware unavailable (${e.localizedMessage ?: "fallback active"})."
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        // Overlay Capture Controls
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Camera Active",
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Button(
                                    onClick = {
                                        val capture = imageCapture ?: return@Button
                                        isCapturing = true
                                        val outputFile = File(
                                            context.cacheDir,
                                            "food_capture_${System.currentTimeMillis()}.jpg"
                                        )
                                        val outputOpts = ImageCapture.OutputFileOptions.Builder(outputFile).build()
                                        capture.takePicture(
                                            outputOpts,
                                            ContextCompat.getMainExecutor(context),
                                            object : ImageCapture.OnImageSavedCallback {
                                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                    isCapturing = false
                                                    capturedPhotoUri = outputFileResults.savedUri ?: Uri.fromFile(outputFile)
                                                }

                                                override fun onError(exception: ImageCaptureException) {
                                                    isCapturing = false
                                                    cameraError = "Capture failed: ${exception.message ?: "unknown error"}"
                                                }
                                            }
                                        )
                                    },
                                    enabled = !isCapturing,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .semantics(mergeDescendants = true) {}
                                ) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isCapturing) "Saving..." else "Capture", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    CameraCaptureMode.CAPTURED_IMAGE -> {
                        AsyncImage(
                            model = capturedPhotoUri,
                            contentDescription = "Captured food photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { capturedPhotoUri = null }
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retake", fontSize = 12.sp)
                            }
                        }
                    }

                    CameraCaptureMode.PERMISSION_REQUIRED,
                    CameraCaptureMode.CAMERA_UNAVAILABLE -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = "Camera access",
                                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = cameraError ?: "Camera permission lets you snap surplus trays directly.",
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!hasCameraPermission) {
                                    Button(
                                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Enable Camera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { galleryLauncher.launch("image/*") },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.inverseOnSurface),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Pick Photo", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (captureMode == CameraCaptureMode.LIVE_PREVIEW) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Or Choose Photo from Gallery")
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Quick Preset Samples
            Text(
                text = "Quick Sample Kerala Menus",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            presets.forEachIndexed { index, preset ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            selectedPreset = index
                            notesHint = preset.notesHint
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (selectedPreset == index) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(10.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (selectedPreset == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPreset == index,
                            onClick = {
                                selectedPreset = index
                                notesHint = preset.notesHint
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(preset.title, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text(
                                preset.notesHint,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = notesHint.ifEmpty { presets[selectedPreset].notesHint },
                onValueChange = { notesHint = it },
                label = { Text("Food Description / Preparation Notes") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                maxLines = 3
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    val finalHint = notesHint.ifEmpty { presets[selectedPreset].notesHint }
                    val finalPhotoUrl = capturedPhotoUri?.toString() ?: presets[selectedPreset].samplePhotoUrl
                    onPhotoSelected(finalPhotoUrl, finalHint)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics(mergeDescendants = true) {},
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.EditNote, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Pre-fill Human-Verified Form", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

// ==========================================
// 9. LISTING DRAFT HELPER REVIEW SCREEN
// ==========================================
@Composable
fun AIDraftAnalysisScreen(
    photoUrl: String,
    notesHint: String,
    donorViewModel: DonorViewModel = viewModel(),
    onConfirmDraft: (AIDraftExtractionDto, String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by donorViewModel.uiState.collectAsState()

    LaunchedEffect(photoUrl, notesHint) {
        donorViewModel.analyzePhotoDraft(photoUrl, notesHint)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Listing Draft Helper",
                subtitle = "Human-Verified Form",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (uiState.isUploadingPhoto || uiState.isAnalyzingDraft) {
                StateLoadingView(
                    message = if (uiState.isUploadingPhoto) {
                        "Uploading food photo securely..."
                    } else {
                        "Preparing editable draft fields from your notes..."
                    }
                )
            } else if (uiState.aiError != null) {
                StateErrorView(
                    title = "Draft Helper Unavailable",
                    message = uiState.aiError ?: "Unable to prepare draft suggestions automatically.",
                    onRetry = { donorViewModel.analyzePhotoDraft(photoUrl, notesHint) }
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { donorViewModel.applyOfflineAiFallback(notesHint) },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Continue with Manual Draft Template")
                }
            } else uiState.aiExtraction?.let { ext ->
                val activePhotoUrl = uiState.resolvedPhotoUrl?.takeIf { it.isNotBlank() } ?: photoUrl
                val previewModel = if (FoodBridgeRepository.isLocalPhotoUri(photoUrl)) {
                    photoUrl
                } else {
                    RetrofitClient.resolveMediaUrl(activePhotoUrl)
                }
                if (previewModel.isNotBlank()) {
                    AsyncImage(
                        model = previewModel,
                        contentDescription = "Captured food photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                uiState.photoUploadWarning?.let { warning ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Photo upload skipped ($warning). Draft generated from your notes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Honest Draft Helper Advisory Banner (§20 — reflect actual detection source, never certify safety)
                val sourceLabel = when (ext.extractionSource.uppercase()) {
                    "GEMINI_VISION_ASSISTED" -> "Gemini Vision"
                    "OPENROUTER_FREE_VISION" -> "Free Vision (OR)"
                    "GROQ_FREE_VISION" -> "Free Vision (Groq)"
                    "LOCAL_ONNX_FOOD101" -> "Local Vision (ONNX)"
                    "RULES_DRAFT_HELPER" -> "Offline Helper"
                    else -> "Template Helper"
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Draft Form Pre-Filled (Human Verification Required)",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = sourceLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Automated detection only suggests editable form values. It does not predict food safety, freshness, or shelf life. You must verify every field and complete the safety checklist before publishing.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                DetailRow("Detected Food", ext.foodName)
                ext.confidence?.let { conf ->
                    DetailRow("Model Confidence", "${(conf * 100).toInt()}% (advisory)")
                }
                DetailRow("Suggested Category", ext.suggestedCategory.replace("_", " "))
                DetailRow("Dietary Classification", ext.suggestedVegNonVeg)
                DetailRow("Estimated Volume", "${ext.suggestedQuantity.toInt()} ${ext.suggestedUnit}")
                DetailRow("Holding Advice", ext.advisoryNotes)
                if (ext.topPredictions.isNotEmpty()) {
                    val altText = ext.topPredictions.joinToString(" • ") { pred ->
                        "${pred.displayName.ifBlank { pred.label }} (${(pred.confidence * 100).toInt()}%)"
                    }
                    DetailRow("Top Visual Matches", altText)
                }

                Spacer(modifier = Modifier.height(28.dp))
                Button(
                    onClick = { onConfirmDraft(ext, activePhotoUrl) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Review, Adjust & Sign Declaration", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

// ==========================================
// 10. CONFIRM DRAFT & PUBLISH FLOW
// ==========================================
@Composable
fun ConfirmDraftScreen(
    extraction: AIDraftExtractionDto,
    photoUrl: String = "",
    donorViewModel: DonorViewModel = viewModel(),
    onPublished: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by donorViewModel.uiState.collectAsState()
    val isIndividual = RetrofitClient.userRole.equals("INDIVIDUAL", ignoreCase = true)
    var title by remember { mutableStateOf(extraction.foodName) }
    var portions by remember { mutableStateOf(extraction.suggestedPortions.toString()) }
    var foodCategory by remember { mutableStateOf(extraction.suggestedCategory) }
    var foodSourceType by remember(isIndividual) {
        mutableStateOf(if (isIndividual) "HOMEMADE" else "COMMERCIAL_PREPARED")
    }
    var isUnopenedPackaged by remember { mutableStateOf(false) }
    var packageExpiryDaysText by remember { mutableStateOf("7") }
    var vegNonVeg by remember { mutableStateOf(extraction.suggestedVegNonVeg) }
    var storageCondition by remember(isIndividual) {
        mutableStateOf(if (isIndividual) "AMBIENT" else "HEATED_WARMER")
    }
    var hoursToConsume by remember { mutableDoubleStateOf(3.5) }
    var pickupAddress by remember(isIndividual) {
        mutableStateOf(
            if (isIndividual) "Kowdiar, Thiruvananthapuram, Kerala 695003"
            else "Palayam, Thiruvananthapuram, Kerala 695034"
        )
    }
    var selectedLat by remember(isIndividual) {
        mutableDoubleStateOf(if (isIndividual) 8.5241 else 8.5022)
    }
    var selectedLon by remember(isIndividual) {
        mutableDoubleStateOf(if (isIndividual) 76.9602 else 76.9522)
    }
    var donorDropoffPossible by remember { mutableStateOf(isIndividual) }
    var recipientPathway by remember { mutableStateOf("BOTH") } // FR-10: ORGANIZATION, INDIVIDUAL, BOTH

    val allergensList = listOf("DAIRY", "NUTS", "GLUTEN", "SOY", "SEAFOOD", "EGGS")
    val selectedAllergens = remember { mutableStateListOf("DAIRY", "NUTS") }

    var humanChecklistConfirmed by remember { mutableStateOf(false) }
    var safetyGuidelinesConfirmed by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.publishedDonation) {
        if (uiState.publishedDonation != null) {
            donorViewModel.resetPublishedFlag()
            onPublished()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Verify & Publish",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = if (isIndividual) "Share Surplus Food Details" else "Food Details & Safety Declaration",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isIndividual)
                    "Simple home food sharing — human-verified form. Confirm your food is fresh, safely packed, and who may receive it."
                else
                    "Human-verified form. Review all fields, recipient pathway, and safety checks before publishing.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (photoUrl.isNotBlank()) {
                AsyncImage(
                    model = RetrofitClient.resolveMediaUrl(photoUrl),
                    contentDescription = "Donation photo preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            uiState.publishError?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Food Title
            OutlinedTextField(
                value = title,
                onValueChange = { title = it; donorViewModel.clearMessages() },
                label = { Text(if (isIndividual) "What food are you sharing?" else "Surplus Food Item Title") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Food Source Type Selector (Homemade vs Unopened Packaged vs Commercial Kitchen)
            Text("Food Source & Preparation", style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(6.dp))
            val sourceOptions = if (isIndividual) {
                listOf(
                    "HOMEMADE" to "Homemade",
                    "PACKAGED_UNOPENED" to "Unopened Packaged",
                    "COMMERCIAL_PREPARED" to "Store / Catering"
                )
            } else {
                listOf(
                    "COMMERCIAL_PREPARED" to "Commercial Kitchen",
                    "PACKAGED_UNOPENED" to "Unopened Packaged",
                    "HOMEMADE" to "Homemade"
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sourceOptions, key = { it.first }) { (code, label) ->
                    FilterChip(
                        selected = foodSourceType == code,
                        onClick = {
                            foodSourceType = code
                            if (code == "PACKAGED_UNOPENED") {
                                foodCategory = "PACKAGED_DRY"
                                storageCondition = "AMBIENT"
                            } else if (foodCategory == "PACKAGED_DRY") {
                                foodCategory = "COOKED_MEALS"
                            }
                            donorViewModel.clearMessages()
                        },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }

            if (foodSourceType == "PACKAGED_UNOPENED") {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isUnopenedPackaged,
                                onCheckedChange = { isUnopenedPackaged = it; donorViewModel.clearMessages() }
                            )
                            Text(
                                text = "Original factory seal is intact and packaging is unopened.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = packageExpiryDaysText,
                            onValueChange = {
                                packageExpiryDaysText = it.filter { ch -> ch.isDigit() }
                                donorViewModel.clearMessages()
                            },
                            label = { Text("Days until Best-Before / Expiry Date") },
                            placeholder = { Text("e.g. 7") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dietary Classification
            Text("Dietary Classification", style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Row {
                FilterChip(
                    selected = vegNonVeg == "VEG",
                    onClick = { vegNonVeg = "VEG" },
                    label = { Text("Vegetarian (Veg)") },
                    leadingIcon = {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                FilterChip(
                    selected = vegNonVeg == "NON_VEG",
                    onClick = { vegNonVeg = "NON_VEG" },
                    label = { Text("Non-Vegetarian") },
                    leadingIcon = {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // FR-10 Recipient Pathway Selector (Organization / Individual / Both)
            Text(
                text = "Recipient Pathway (FR-10)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Choose who can request this donation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            EditorialSegmentedTabs(
                options = listOf("Organization", "Individual", "Both"),
                selectedIndex = when (recipientPathway) {
                    "ORGANIZATION" -> 0
                    "INDIVIDUAL" -> 1
                    else -> 2
                },
                onSelect = { idx ->
                    recipientPathway = when (idx) {
                        0 -> "ORGANIZATION"
                        1 -> "INDIVIDUAL"
                        else -> "BOTH"
                    }
                }
            )
            if (recipientPathway == "INDIVIDUAL" || recipientPathway == "BOTH") {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Individual recipient privacy notice",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Individual privacy: there is no public directory of individuals. Exact recipient identity, phone, and address stay hidden until a claim/task is authorized for handoff.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Portions Stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total Available Portions", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Approx. ${((portions.toIntOrNull() ?: 0) * 0.40).toInt()} kg",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(
                        onClick = {
                            val cur = portions.toIntOrNull() ?: 10
                            if (cur > 10) portions = (cur - 10).toString()
                        }
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease portions")
                    }
                    OutlinedTextField(
                        value = portions,
                        onValueChange = { portions = it.filter { ch -> ch.isDigit() }; donorViewModel.clearMessages() },
                        modifier = Modifier.width(84.dp).padding(horizontal = 4.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val cur = portions.toIntOrNull() ?: 0
                            portions = (cur + 10).toString()
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase portions")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Storage Condition
            Text(
                text = if (isIndividual) "How has the food been stored?" else "Holding Storage Declared",
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            val storageOptions = if (isIndividual) {
                listOf(
                    Pair("AMBIENT", "Room Temperature (Covered clean container)"),
                    Pair("REFRIGERATED", "Home Refrigerator (<4°C)"),
                    Pair("HEATED_WARMER", "Kept Hot (>60°C)")
                )
            } else {
                listOf(
                    Pair("HEATED_WARMER", "Heated Warmer (Maintained >60°C)"),
                    Pair("AMBIENT", "Ambient Room Temperature"),
                    Pair("REFRIGERATED", "Commercial Cold Holding (<4°C)")
                )
            }
            storageOptions.forEach { (cond, label) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { storageCondition = cond }
                        .padding(vertical = 4.dp)
                ) {
                    RadioButton(
                        selected = storageCondition == cond,
                        onClick = { storageCondition = cond },
                        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(label, fontSize = 13.sp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Consume-by Expiry Time
            Text("Safe Consume-by Window: $hoursToConsume hours", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = hoursToConsume.toFloat(),
                onValueChange = { hoursToConsume = it.toDouble() },
                valueRange = 1.5f..12f,
                steps = 7,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Allergens Checklist
            Text("Declared Allergens", style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(allergensList, key = { it }) { allergen ->
                    val isChecked = selectedAllergens.contains(allergen)
                    FilterChip(
                        selected = isChecked,
                        onClick = {
                            if (isChecked) selectedAllergens.remove(allergen)
                            else selectedAllergens.add(allergen)
                        },
                        label = { Text(allergen) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Pickup Map Pin Picker & Address Search
            Text(
                text = if (isIndividual) "Pickup Area & Map Pin" else "Pickup Location & Map Pin",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(modifier = Modifier.height(8.dp))
            FoodBridgeMapPicker(
                latitude = selectedLat,
                longitude = selectedLon,
                addressText = pickupAddress,
                showPrivacyCircleHint = isIndividual,
                onLocationSelected = { lat, lon, resolvedAddress ->
                    selectedLat = lat
                    selectedLon = lon
                    if (resolvedAddress.isNotBlank()) {
                        pickupAddress = resolvedAddress
                    }
                    donorViewModel.clearMessages()
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Pickup Address
            OutlinedTextField(
                value = pickupAddress,
                onValueChange = { pickupAddress = it; donorViewModel.clearMessages() },
                label = { Text(if (isIndividual) "Pickup Address / Neighborhood" else "Pickup Location Address") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            )

            if (isIndividual) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Privacy protection: your exact street address is hidden on public feeds and revealed only after a verified recipient or volunteer claims your donation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "I can also drop off at a nearby shelter/point",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = donorDropoffPossible,
                    onCheckedChange = { donorDropoffPossible = it }
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Mandatory Safety Checklist
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Mandatory Pre-Publish Safety Checklist (FR-21)",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "FoodBridge coordinates listings and handoffs; it does not inspect, test, or certify food safety.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = humanChecklistConfirmed,
                            onCheckedChange = { humanChecklistConfirmed = it },
                            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "I physically inspected this food. It was prepared within safe holding standards and is safe for consumption.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = safetyGuidelinesConfirmed,
                            onCheckedChange = { safetyGuidelinesConfirmed = it },
                            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Food will remain in temperature-controlled containers until shelter pickup.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val resolvedDonorCategory = if (isIndividual) {
                "INDIVIDUAL"
            } else {
                RetrofitClient.sessionManager.currentSession?.donorCategory ?: "BUSINESS"
            }
            FoodBridgeLegalComplianceCard(donorCategory = resolvedDonorCategory)

            Spacer(modifier = Modifier.height(18.dp))

            val validQty = (portions.toDoubleOrNull() ?: 0.0) > 0.0
            EditorialPillButton(
                text = if (uiState.isPublishing) {
                    "Publishing Surplus..."
                } else if (isIndividual) {
                    "Donate Food Now"
                } else {
                    "Publish Surplus for Shelters & Volunteers"
                },
                icon = Icons.Default.CheckCircle,
                isLoading = uiState.isPublishing,
                enabled = humanChecklistConfirmed && safetyGuidelinesConfirmed && validQty && title.isNotBlank() && !uiState.isPublishing,
                onClick = {
                    val isDemoOffline = RetrofitClient.sessionManager.currentSession?.isDemoOffline == true
                    val photoList = if (
                        photoUrl.startsWith("http://", ignoreCase = true) ||
                        photoUrl.startsWith("https://", ignoreCase = true) ||
                        photoUrl.startsWith("/uploads/", ignoreCase = true) ||
                        (isDemoOffline && photoUrl.isNotBlank())
                    ) {
                        listOf(photoUrl)
                    } else {
                        emptyList()
                    }
                    donorViewModel.publishDonation(
                        title = title,
                        foodCategory = foodCategory,
                        vegNonVeg = vegNonVeg,
                        portionsText = portions,
                        unit = extraction.suggestedUnit.ifBlank { "PORTIONS" },
                        storageCondition = storageCondition,
                        allergens = selectedAllergens.toList(),
                        pickupAddress = pickupAddress,
                        consumeByHours = hoursToConsume,
                        humanChecklistConfirmed = humanChecklistConfirmed,
                        safetyGuidelinesConfirmed = safetyGuidelinesConfirmed,
                        notes = "[Pathway: $recipientPathway] ${extraction.advisoryNotes}",
                        photoUrls = photoList,
                        foodSourceType = foodSourceType,
                        isUnopenedPackaged = if (foodSourceType == "PACKAGED_UNOPENED") isUnopenedPackaged else null,
                        packageExpiryDays = if (foodSourceType == "PACKAGED_UNOPENED") packageExpiryDaysText.toIntOrNull() else null,
                        donorDropoffPossible = donorDropoffPossible,
                        latitude = selectedLat,
                        longitude = selectedLon,
                        allowedPathways = recipientPathway
                    )
                }
            )
        }
    }
}

// ==========================================
// 11. DONATION LIFECYCLE & DETAIL SCREEN
// ==========================================
@Composable
fun DonationDetailScreen(
    donationId: String,
    donorViewModel: DonorViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by donorViewModel.uiState.collectAsState()
    val isIndividual = RetrofitClient.userRole.equals("INDIVIDUAL", ignoreCase = true)
    val donation = uiState.selectedDonation
    var showCancelDialog by remember { mutableStateOf(false) }
    var cancelReason by remember(isIndividual) {
        mutableStateOf(if (isIndividual) "Shared with neighbors / family" else "Consumed by restaurant staff")
    }

    LaunchedEffect(donationId) {
        donorViewModel.loadDonationDetail(donationId)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Donation Lifecycle",
                subtitle = "Traceability & Claim Details",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                actions = {
                    IconButton(onClick = { donorViewModel.loadDonationDetail(donationId) }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh donation detail",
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
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (uiState.isDetailLoading && donation == null) {
                StateLoadingView(message = "Loading donation traceability...")
            } else if (uiState.detailError != null && donation == null) {
                StateErrorView(
                    title = "Unable to load donation",
                    message = uiState.detailError ?: "Unknown error",
                    onRetry = { donorViewModel.loadDonationDetail(donationId) }
                )
            } else if (donation == null) {
                StateEmptyView(
                    icon = Icons.Default.SearchOff,
                    title = "Donation Not Found",
                    message = "The requested listing could not be found.",
                    actionLabel = "Back to Listings",
                    onAction = onNavigateBack
                )
            } else {
                uiState.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                uiState.actionMessage?.let { msg ->
                    SemanticActionBanner(message = msg)
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(donation.state)
                    UrgencyBadge(hoursLeft = TimeUtils.hoursRemainingFromNow(donation.consumeByTimestamp))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = donation.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Listed by ${donation.donorOrgName ?: "Donor"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                donation.photoUrls.firstOrNull()?.takeIf { it.isNotBlank() }?.let { primaryPhoto ->
                    Spacer(modifier = Modifier.height(14.dp))
                    AsyncImage(
                        model = RetrofitClient.resolveMediaUrl(primaryPhoto),
                        contentDescription = "Photo of ${donation.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Portions Progress Metric
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Portions Distribution", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Claimed / Allocated", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${donation.claimedQuantity.toInt()} ${donation.unit}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Remaining Available", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${donation.availableQuantity.toInt()} ${donation.unit}",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        val progress = if (donation.totalQuantity > 0) {
                            (donation.claimedQuantity / donation.totalQuantity).toFloat().coerceIn(0f, 1f)
                        } else 0f
                        EditorialAnimatedProgressBar(
                            progress = progress,
                            modifier = Modifier.height(8.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Specifications
                Text("Safety & Logistics Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                DetailRow("Food Source", donation.foodSourceDisplayLabel())
                DetailRow("Recipient Pathway", pathwayDisplayLabel(extractPathwayFromNotes(donation.additionalNotes)))
                if (donation.foodSourceType == "PACKAGED_UNOPENED") {
                    DetailRow("Original Seal", if (donation.isUnopenedPackaged == true) "Verified Unopened" else "Not confirmed")
                }
                DetailRow("Category", donation.foodCategory.replace("_", " "))
                DetailRow("Dietary", if (donation.vegNonVeg == "VEG") "Vegetarian" else "Non-Vegetarian")
                DetailRow("Storage Declared", donation.storageConditionDeclared)
                DetailRow("Declared Allergens", donation.allergensDeclared.joinToString(", ").ifEmpty { "None declared" })
                DetailRow("Pickup Address", donation.pickupAddress)
                DetailRow("Consume-by Deadline", TimeUtils.formatShortDisplay(donation.consumeByTimestamp))

                if (donation.donorType == "INDIVIDUAL") {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Household donor privacy active: full street address is shared only with verified recipients/volunteers who claim portions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Dual-Channel Allocations & Distribution Monitoring (P04-T05)
                Text(
                    text = "Dual-Channel Allocations & Batches",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.allocations.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No allocations claimed yet across Direct Volunteer or NGO channels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        uiState.allocations.forEach { alloc ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = CardDefaults.outlinedCardBorder().copy(
                                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = if (alloc.channelType == "DIRECT_VOLUNTEER") "Direct Volunteer" else "NGO Distribution",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        StatusBadge(alloc.claimStatus)
                                    }
                                    Text(
                                        text = alloc.recipientOrgName ?: alloc.volunteerName ?: "Assigned Channel Partner",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    EditorialStatStrip(
                                        stats = listOf(
                                            EditorialStatItem("${alloc.claimedQuantity.toInt()}", "Allocated"),
                                            EditorialStatItem("${alloc.collectedQuantity.toInt()}", "Collected"),
                                            EditorialStatItem("${alloc.deliveredQuantity.toInt()}", "Delivered"),
                                            EditorialStatItem("${alloc.confirmedQuantity.toInt()}", "Confirmed", highlighted = true)
                                        )
                                    )
                                    if (alloc.batches.isNotEmpty()) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                        alloc.batches.forEach { b ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "${b.recipientGroupName ?: "Community Group"} (${b.estimatedPortions})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                StatusBadge(b.status)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Live Traceability Timeline
                Text("Live Traceability Timeline", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.traceabilityEvents.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "No traceability events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            uiState.traceabilityEvents.forEachIndexed { idx, event ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = event.event.replace("_", " "),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = event.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (event.timestamp.isNotBlank()) {
                                            Text(
                                                text = TimeUtils.formatShortDisplay(event.timestamp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (idx < uiState.traceabilityEvents.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }

                if (donation.state in listOf("DRAFT", "AVAILABLE", "PARTIALLY_CLAIMED")) {
                    Spacer(modifier = Modifier.height(20.dp))
                    OutlinedButton(
                        onClick = { showCancelDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cancel Surplus Listing", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                SafetyDisclaimerCard()
            }
        }
    }

    if (showCancelDialog && donation != null) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Cancel Surplus Listing?", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Cancelling will remove '${donation.title}' from active rescue matching.")
                    Spacer(modifier = Modifier.height(10.dp))
                    val cancelOptions = if (isIndividual) {
                        listOf("Shared with neighbors / family", "Food storage / quality concern", "Entered wrong quantity")
                    } else {
                        listOf("Consumed by restaurant staff", "Temperature holding issue", "Incorrect quantity entered")
                    }
                    cancelOptions.forEach { r ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { cancelReason = r }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = cancelReason == r, onClick = { cancelReason = r })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(r, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        donorViewModel.cancelDonation(donation.id, cancelReason)
                        showCancelDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Confirm Cancellation")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text("Keep Active")
                }
            }
        )
    }
}
