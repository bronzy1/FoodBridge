package org.foodbridge.app.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.foodbridge.app.core.location.GeocoderService
import org.foodbridge.app.core.location.PlaceSuggestion
import org.foodbridge.app.core.theme.ForestGreenDeep
import org.foodbridge.app.core.theme.ForestGreenPrimary
import org.foodbridge.app.core.theme.UrgentAmber
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor

data class DiscoveryMapPin(
    val id: String,
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val isPrivacyMasked: Boolean,
    val isUrgent: Boolean
)

private fun createCustomPinDrawable(
    context: Context,
    fillColorInt: Int,
    label: String
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val sizePx = (36 * density).toInt()
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, sizePx * 0.45f, borderPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColorInt
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, sizePx * 0.37f, fillPaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, cx, textY, textPaint)
    return BitmapDrawable(context.resources, bmp)
}

@SuppressLint("MissingPermission")
private fun readLastKnownLocation(context: Context): GeoPoint? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    for (p in providers) {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null
        val loc = lm.getLastKnownLocation(p)
        if (loc != null) return GeoPoint(loc.latitude, loc.longitude)
    }
    return null
}

/**
 * Interactive OpenStreetMap pickup location picker:
 * - Supports searching places (Nominatim + local Kerala landmark fallback)
 * - Tap anywhere on map to reposition pin & reverse-geocode address
 * - Handles location permission gracefully with clear inline notice if denied
 */
@Composable
fun FoodBridgeMapPicker(
    latitude: Double,
    longitude: Double,
    addressText: String,
    showPrivacyCircleHint: Boolean = false,
    onLocationSelected: (lat: Double, lon: Double, resolvedAddress: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf<String?>(null) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    val primaryArgb = ForestGreenPrimary.toArgb()

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it }
        if (granted) {
            permissionDeniedNote = null
            val point = readLastKnownLocation(context)
            if (point != null) {
                mapViewRef?.controller?.animateTo(point, 15.5, 450L)
                scope.launch {
                    val label = GeocoderService.reverseGeocode(point.latitude, point.longitude)
                    onLocationSelected(point.latitude, point.longitude, label)
                }
            } else {
                permissionDeniedNote = "GPS fix unavailable; tap the map or search an address to pin pickup."
            }
        } else {
            permissionDeniedNote = "Location permission declined — search your neighborhood or tap anywhere on the map to place the pin."
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { q ->
                    searchQuery = q
                    if (q.length >= 2) {
                        isSearching = true
                        scope.launch {
                            suggestions = GeocoderService.searchPlaces(q)
                            isSearching = false
                        }
                    } else {
                        suggestions = emptyList()
                    }
                },
                label = { Text("Search neighborhood or landmark") },
                placeholder = { Text("e.g. Kowdiar, Pattom, Palayam") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = ""; suggestions = emptyList() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )

            FilledTonalIconButton(
                onClick = {
                    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (hasLoc) {
                        val pt = readLastKnownLocation(context)
                        if (pt != null) {
                            permissionDeniedNote = null
                            mapViewRef?.controller?.animateTo(pt, 15.5, 450L)
                            scope.launch {
                                val resolved = GeocoderService.reverseGeocode(pt.latitude, pt.longitude)
                                onLocationSelected(pt.latitude, pt.longitude, resolved)
                            }
                        } else {
                            permissionDeniedNote = "GPS fix unavailable; tap map or search a Kerala area below."
                        }
                    } else {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                },
                modifier = Modifier
                    .size(52.dp)
                    .semantics { contentDescription = "Center map on my current location" }
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }

        if (suggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    suggestions.take(4).forEachIndexed { idx, suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    searchQuery = suggestion.displayName
                                    suggestions = emptyList()
                                    val pt = GeoPoint(suggestion.latitude, suggestion.longitude)
                                    mapViewRef?.controller?.animateTo(pt, 15.5, 450L)
                                    onLocationSelected(suggestion.latitude, suggestion.longitude, suggestion.displayName)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = suggestion.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (idx < suggestions.take(4).lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }

        permissionDeniedNote?.let { note ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        controller.setZoom(14.5)
                        controller.setCenter(GeoPoint(latitude, longitude))
                        mapViewRef = this
                    }
                },
                update = { mapView ->
                    mapView.overlays.clear()
                    val point = GeoPoint(latitude, longitude)

                    if (showPrivacyCircleHint) {
                        val privacyCircle = Polygon().apply {
                            points = Polygon.pointsAsCircle(point, 450.0)
                            fillPaint.color = AndroidColor.argb(34, 25, 25, 24)
                            outlinePaint.color = primaryArgb
                            outlinePaint.strokeWidth = 3f
                        }
                        mapView.overlays.add(privacyCircle)
                    }

                    val marker = Marker(mapView).apply {
                        position = point
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = createCustomPinDrawable(mapView.context, primaryArgb, "P")
                        title = addressText.ifBlank { "Selected Pickup Point" }
                    }
                    mapView.overlays.add(marker)

                    val tapEvents = MapEventsOverlay(object : MapEventsReceiver {
                        override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                            if (p != null) {
                                scope.launch {
                                    val resolved = GeocoderService.reverseGeocode(p.latitude, p.longitude)
                                    onLocationSelected(p.latitude, p.longitude, resolved)
                                }
                            }
                            return true
                        }
                        override fun longPressHelper(p: GeoPoint?): Boolean = false
                    })
                    mapView.overlays.add(tapEvents)
                    mapView.controller.setCenter(point)
                    mapView.invalidate()
                },
                modifier = Modifier.fillMaxSize()
            )

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = if (showPrivacyCircleHint) {
                        "Tap map to adjust pin • 450m privacy zone shown publicly"
                    } else {
                        "Tap map to move pickup pin"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * OpenStreetMap Discovery Map displaying verified business/org pins + dashed ~500m privacy zones
 * for household donors before claims are made.
 */
@Composable
fun FoodBridgeDiscoveryMap(
    pins: List<DiscoveryMapPin>,
    selectedPinId: String?,
    onPinSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryArgb = ForestGreenPrimary.toArgb()
    val urgentArgb = UrgentAmber.toArgb()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        AndroidView(
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(13.2)
                    val first = pins.firstOrNull()
                    controller.setCenter(
                        if (first != null) GeoPoint(first.latitude, first.longitude)
                        else GeoPoint(9.9816, 76.2798)
                    )
                }
            },
            update = { mapView ->
                mapView.overlays.clear()
                pins.forEach { pin ->
                    val pt = GeoPoint(pin.latitude, pin.longitude)
                    val isSelected = pin.id == selectedPinId
                    val colorInt = if (pin.isUrgent) urgentArgb else primaryArgb

                    if (pin.isPrivacyMasked) {
                        val circle = Polygon().apply {
                            points = Polygon.pointsAsCircle(pt, 500.0)
                            fillPaint.color = AndroidColor.argb(if (isSelected) 54 else 28, 25, 25, 24)
                            outlinePaint.color = colorInt
                            outlinePaint.strokeWidth = if (isSelected) 4f else 2.5f
                        }
                        mapView.overlays.add(circle)
                    }

                    val marker = Marker(mapView).apply {
                        position = pt
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = createCustomPinDrawable(
                            mapView.context,
                            colorInt,
                            if (pin.isPrivacyMasked) "H" else "D"
                        )
                        title = pin.title
                        snippet = pin.subtitle
                        setOnMarkerClickListener { _, _ ->
                            onPinSelected(pin.id)
                            true
                        }
                    }
                    mapView.overlays.add(marker)
                }

                val focus = pins.find { it.id == selectedPinId } ?: pins.firstOrNull()
                if (focus != null) {
                    mapView.controller.animateTo(GeoPoint(focus.latitude, focus.longitude))
                }
                mapView.invalidate()
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Volunteer & Recipient Route Map preview displaying Point A (Pickup) -> Route Line -> Point B (Dropoff)
 * with zero-cost OpenStreetMap tiles and external navigation handoff button.
 */
@Composable
fun FoodBridgeRouteMap(
    pickupLat: Double,
    pickupLon: Double,
    pickupLabel: String,
    dropoffLat: Double,
    dropoffLon: Double,
    dropoffLabel: String,
    onNavigateExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryArgb = ForestGreenPrimary.toArgb()
    val dropoffArgb = UrgentAmber.toArgb()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(185.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        AndroidView(
            factory = { ctx ->
                MapView(ctx).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    controller.setZoom(13.5)
                }
            },
            update = { mapView ->
                mapView.overlays.clear()
                val pointA = GeoPoint(pickupLat, pickupLon)
                val pointB = GeoPoint(dropoffLat, dropoffLon)

                val routeLine = Polyline().apply {
                    setPoints(listOf(pointA, pointB))
                    outlinePaint.color = primaryArgb
                    outlinePaint.strokeWidth = 7f
                }
                mapView.overlays.add(routeLine)

                mapView.overlays.add(Marker(mapView).apply {
                    position = pointA
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = createCustomPinDrawable(mapView.context, primaryArgb, "A")
                    title = pickupLabel
                })
                mapView.overlays.add(Marker(mapView).apply {
                    position = pointB
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = createCustomPinDrawable(mapView.context, dropoffArgb, "B")
                    title = dropoffLabel
                })

                val centerLat = (pickupLat + dropoffLat) / 2.0
                val centerLon = (pickupLon + dropoffLon) / 2.0
                mapView.controller.setCenter(GeoPoint(centerLat, centerLon))
                val minLat = minOf(pickupLat, dropoffLat) - 0.015
                val maxLat = maxOf(pickupLat, dropoffLat) + 0.015
                val minLon = minOf(pickupLon, dropoffLon) - 0.015
                val maxLon = maxOf(pickupLon, dropoffLon) + 0.015
                mapView.post {
                    try {
                        mapView.zoomToBoundingBox(BoundingBox(maxLat, maxLon, minLat, minLon), false, 48)
                    } catch (_: Exception) {
                        // Safe no-op during unmeasured preview passes
                    }
                }
                mapView.invalidate()
            },
            modifier = Modifier.fillMaxSize()
        )

        FilledTonalButton(
            onClick = onNavigateExternal,
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .defaultMinSize(minHeight = 48.dp)
        ) {
            Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Navigate", fontWeight = FontWeight.Bold)
        }
    }
}
