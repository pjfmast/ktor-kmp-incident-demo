package incident.client.incidents.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import incident.client.core.designsystem.icons.CloseIcon
import incident.client.core.platform.GeoLocation
import incident.client.core.util.UiText
import incident.client.incidents.ui.IncidentDisplayHelper
import incident.client.incidents.ui.IncidentDisplayHelper.formatDateForDisplay
import incident.client.management.ui.PriorityChip
import incident.client.resources.*
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.stringResource
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraMoveReason
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LocationIndicatorLayer
import org.maplibre.compose.location.LocationAccuracy
import org.maplibre.compose.location.LocationBackendAvailability
import org.maplibre.compose.location.LocationMeasurement
import org.maplibre.compose.location.LocationPermission
import org.maplibre.compose.location.LocationRequest
import org.maplibre.compose.location.LocationTrackingStatus
import org.maplibre.compose.location.rememberLocationState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.Feature.Companion.getStringProperty
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Position

/**
 * MapLibre map used to show incidents and pick a location on every platform. Incident markers are
 * fitted to the available map area until the user moves the camera. GPS location is available only
 * on Android; other platforms can still select a location by clicking the map.
 */
@OptIn(FlowPreview::class)
@Composable
fun IncidentMap(
    modifier: Modifier = Modifier,
    incidents: List<IncidentResponse>,
    isLocationSelectionEnabled: Boolean = false,
    allowDetailNavigation: Boolean = false,
    onIncidentClick: (IncidentResponse) -> Unit = {},
    onLocationSelected: (Double, Double) -> Unit = { _, _ -> },
    onMapTouch: (Boolean) -> Unit = {},
    shouldRequestLocationPermission: Boolean = false,
    shouldUseCurrentLocation: Boolean = false,
    onLocationPermissionHandled: () -> Unit = {},
    onCurrentLocationUsed: () -> Unit = {},
    onLocationError: (UiText) -> Unit = {}
) {
    val locationState = rememberLocationState(
        request = LocationRequest {
            accuracy = LocationAccuracy.High
            minimumInterval = 5.seconds
        }
    )
    val userLocation = locationState.lastLocation?.position?.let { position ->
        GeoLocation(position.latitude, position.longitude)
    }
    var selectedLocation by remember { mutableStateOf<GeoLocation?>(null) }

    LaunchedEffect(shouldRequestLocationPermission) {
        if (!shouldRequestLocationPermission) return@LaunchedEffect

        val currentPermission = locationState.permission
        if (currentPermission is LocationPermission.Granted) {
            onLocationPermissionHandled()
            return@LaunchedEffect
        }
        if (currentPermission is LocationPermission.NotGranted && currentPermission.canRequest == false) {
            onLocationPermissionHandled()
            onLocationError(UiText.of(Res.string.error_location_permission_denied))
            onCurrentLocationUsed()
            return@LaunchedEffect
        }

        locationState.requestPermission()
        val permissionAfterRequest = withTimeoutOrNull(60.seconds) {
            snapshotFlow { locationState.permission }
                .first { it is LocationPermission.Granted || it != currentPermission }
        }
        onLocationPermissionHandled()
        if (permissionAfterRequest !is LocationPermission.Granted) {
            onLocationError(UiText.of(Res.string.error_location_permission_denied))
            onCurrentLocationUsed()
        }
    }

    var selectedIncident by remember { mutableStateOf<IncidentResponse?>(null) }

    val incidentsGeoJson = remember(incidents, incidents.map { it.id to it.latitude to it.longitude }) {
        createIncidentsGeoJson(incidents).takeIf { it.features.isNotEmpty() }
            ?: FeatureCollection(features = listOf(
                Feature(
                    geometry = Point(Position(longitude = 0.0, latitude = 0.0)),
                    properties = buildJsonObject { }
                )
            ))
    }

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri("https://tiles.openfreemap.org/styles/liberty"),
        initialCameraPosition = calculateInitialCamera(incidents, userLocation).toCameraPosition()
    ) {
        val incidentsSource = rememberGeoJsonSource(GeoJsonData.Features(incidentsGeoJson))

        val selectedLocationSource = selectedLocation?.let { location ->
            val feature = Feature(
                geometry = Point(location.toPosition()),
                properties = buildJsonObject { }
            )
            rememberGeoJsonSource(GeoJsonData.Features(FeatureCollection(features = listOf(feature))))
        }

        CircleLayer(
            id = "incidents-outer",
            source = incidentsSource,
            radius = const(10.dp),
            color = const(Color.Red),
            onClick = { features ->
                val feature = features.firstOrNull()
                val id = feature?.getStringProperty("id")?.toLongOrNull()
                if (id != null) incidents.find { it.id == id }?.let { selectedIncident = it }
                ClickResult.Consume
            }
        )

        CircleLayer(
            id = "incidents-inner",
            source = incidentsSource,
            radius = const(4.dp),
            color = const(Color.White)
        )

        selectedLocationSource?.let { source ->
            CircleLayer(id = "selected-location-outer", source = source, radius = const(12.dp), color = const(Color(0xFF2196F3)))
            CircleLayer(id = "selected-location-inner", source = source, radius = const(6.dp), color = const(Color.White))
        }

        LocationIndicatorLayer(
            id = "user-location",
            locationState = locationState,
            onClick = {
                val location = userLocation
                if (location != null && isLocationSelectionEnabled) {
                    selectedLocation = location
                    onLocationSelected(location.latitude, location.longitude)
                    ClickResult.Consume
                } else {
                    ClickResult.Pass
                }
            }
        )
    }

    var autoFit by remember { mutableStateOf(true) }

    suspend fun fitIncidents(animated: Boolean) {
        val bounds = incidents.takeIf { it.hasDistinctLocations() }?.toBoundingBox()
        if (bounds != null) {
            val fit = CameraFit(
                fitPadding = DpPadding(
                    left = 48.dp,
                    top = 48.dp,
                    right = 48.dp,
                    bottom = 48.dp
                )
            )
            if (animated) {
                mapState.animateCameraToBounds(
                    boundingBox = bounds,
                    fit = fit,
                    animation = CameraAnimation.Ease { duration = 0.5.seconds }
                )
            } else {
                mapState.fitCameraToBounds(boundingBox = bounds, fit = fit)
            }
        } else {
            val newCamera = calculateInitialCamera(incidents, userLocation).toCameraPosition()
            mapState.animateCamera(newCamera.toCameraUpdate(), CameraAnimation.Ease { duration = 0.5.seconds })
        }
    }

    val hasUserLocation = userLocation != null
    LaunchedEffect(hasUserLocation, incidents) {
        autoFit = true
        fitIncidents(animated = true)
    }

    LaunchedEffect(mapState) {
        snapshotFlow { mapState.cameraMoveReason }
            .collect { reason ->
                if (reason == CameraMoveReason.Gesture) autoFit = false
            }
    }

    LaunchedEffect(mapState) {
        snapshotFlow { mapState.viewport?.size }
            .filterNotNull()
            .distinctUntilChanged()
            .drop(1)
            .debounce(300)
            .collect {
                if (autoFit) fitIncidents(animated = false)
            }
    }

    LaunchedEffect(shouldUseCurrentLocation) {
        if (!shouldUseCurrentLocation) return@LaunchedEffect

        snapshotFlow { locationState.permission }
            .first { it is LocationPermission.Granted }

        if (locationState.availability != LocationBackendAvailability.Available) {
            onLocationError(UiText.of(Res.string.error_location_unavailable))
            onCurrentLocationUsed()
            return@LaunchedEffect
        }

        if (locationState.status is LocationTrackingStatus.Unavailable) {
            locationState.retry()
        }

        val latestMeasurement = withTimeoutOrNull(15.seconds) {
            snapshotFlow { locationState.lastLocation to locationState.status }
                .first { update ->
                    update.first?.isRecent() == true || update.second is LocationTrackingStatus.Unavailable
                }
                .first
                .takeIf { it?.isRecent() == true }
        }
        if (latestMeasurement != null) {
            val position = latestMeasurement.position
            val location = GeoLocation(position.latitude, position.longitude)
            selectedLocation = location
            onLocationSelected(location.latitude, location.longitude)
            autoFit = false
            mapState.animateCamera(
                CameraUpdate(center = location.toPosition(), zoom = 15.0),
                CameraAnimation.Ease { duration = 0.8.seconds }
            )
        } else {
            onLocationError(UiText.of(Res.string.error_location_unavailable))
        }
        onCurrentLocationUsed()
    }

    val mapInteractions = remember(isLocationSelectionEnabled) {
        MapInteractions {
            callbacks {
                click {
                    onUnhandled { clickEvent ->
                        val position = clickEvent.position
                        if (position != null && isLocationSelectionEnabled) {
                            selectedLocation = GeoLocation(position.latitude, position.longitude)
                            onLocationSelected(position.latitude, position.longitude)
                            ClickResult.Consume
                        } else {
                            selectedIncident = null
                            ClickResult.Pass
                        }
                    }
                }
            }
        }
    }

    Box(modifier = modifier) {
        MaplibreMap(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            when {
                                event.changes.any { it.pressed } -> onMapTouch(true)
                                event.changes.all { !it.pressed } -> onMapTouch(false)
                            }
                        }
                    }
                },
            state = mapState,
            interactions = mapInteractions
        )

        selectedIncident?.let { incident ->
            IncidentInfoCard(
                incident = incident,
                allowDetailNavigation = allowDetailNavigation,
                onClose = { selectedIncident = null },
                onNavigateToDetails = {
                    onIncidentClick(incident)
                    selectedIncident = null
                }
            )
        }
    }
}

// ---------------------- INCIDENT CARD & CHIP HELPERS ----------------------

@Composable
fun IncidentInfoCard(
    incident: IncidentResponse,
    allowDetailNavigation: Boolean,
    onClose: () -> Unit,
    onNavigateToDetails: () -> Unit = {}
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = IncidentDisplayHelper.formatCategoryText(incident.category),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip(status = incident.status)
                            PriorityChip(priority = incident.priority)
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = CloseIcon,
                            contentDescription = stringResource(Res.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                incident.description.takeIf { it.isNotBlank() }?.let { description ->
                    Text(
                        text = description.take(120) + if (description.length > 120) "..." else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Due date",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatDateForDisplay(incident.dueAt),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (allowDetailNavigation) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(Res.string.go_to_details),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable { onNavigateToDetails() }
                    )
                }
            }
        }
    }
}

@Composable
fun StatusChip(status: Status) {
    val [backgroundColor, textColor] = when (status) {
        Status.REPORTED -> Color(0xFFE3F2FD) to Color(0xFF1976D2)
        Status.ASSIGNED -> Color(0xFFFFF3E0) to Color(0xFFF57C00)
        Status.RESOLVED -> Color(0xFFE8F5E9) to Color(0xFF388E3C)
    }

    Surface(shape = RoundedCornerShape(16.dp), color = backgroundColor) {
        Text(
            text = IncidentDisplayHelper.formatStatusText(status).uppercase(),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun PriorityChip(priority: Priority) {
    val [backgroundColor, textColor] = when (priority) {
        Priority.LOW -> Color(0xFFE8F5E9) to Color(0xFF388E3C)
        Priority.NORMAL -> Color(0xFFE3F2FD) to Color(0xFF1976D2)
        Priority.HIGH -> Color(0xFFFFF3E0) to Color(0xFFF57C00)
        Priority.CRITICAL -> Color(0xFFFFEBEE) to Color(0xFFC62828)
    }

    Surface(shape = RoundedCornerShape(16.dp), color = backgroundColor) {
        Text(
            text = IncidentDisplayHelper.formatPriorityText(priority).uppercase(),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}



// ---------------------- CAMERA HELPERS ----------------------

/** Platform-neutral camera position: centre and zoom level (0 = whole world, ~15 = street level). */
data class MapCamera(val latitude: Double, val longitude: Double, val zoom: Double)

internal fun calculateInitialCamera(
    incidents: List<IncidentResponse>,
    userLocation: GeoLocation?
): MapCamera {
    if (incidents.isEmpty()) {
        return if (userLocation != null) {
            MapCamera(latitude = userLocation.latitude, longitude = userLocation.longitude, zoom = 15.0)
        } else {
            MapCamera(latitude = 52.0, longitude = 5.0, zoom = 7.0)
        }
    }

    val latitudes = incidents.map { it.latitude }
    val longitudes = incidents.map { it.longitude }

    var minLat = latitudes.minOrNull() ?: 52.0
    var maxLat = latitudes.maxOrNull() ?: 52.0
    var minLon = longitudes.minOrNull() ?: 5.0
    var maxLon = longitudes.maxOrNull() ?: 5.0

    val centerLat = (minLat + maxLat) / 2
    val centerLon = (minLon + maxLon) / 2

    return MapCamera(latitude = centerLat, longitude = centerLon, zoom = 15.0)
}

private fun List<IncidentResponse>.hasDistinctLocations() =
    distinctBy { it.latitude to it.longitude }.size >= 2

private fun List<IncidentResponse>.toBoundingBox(): BoundingBox = BoundingBox(
    Position(longitude = minOf { it.longitude }, latitude = minOf { it.latitude }),
    Position(longitude = maxOf { it.longitude }, latitude = maxOf { it.latitude })
)

private fun GeoLocation.toPosition() = Position(longitude = longitude, latitude = latitude)

private fun LocationMeasurement.isRecent(): Boolean {
    val age = Clock.System.now() - measuredAt
    return age >= Duration.ZERO && age <= 30.seconds
}

/** Converts the platform-neutral [MapCamera] to MapLibre's camera position. */
private fun MapCamera.toCameraPosition() =
    CameraPosition(center = Position(longitude = longitude, latitude = latitude), zoom = zoom)

private fun createIncidentsGeoJson(incidents: List<IncidentResponse>): FeatureCollection<Point, JsonObject?> {
    val features = incidents.mapNotNull { incident ->
        try {
            Feature(
                geometry = Point(GeoLocation(incident.latitude, incident.longitude).toPosition()),
                properties = buildJsonObject {
                    put("id", incident.id.toString())
                    put("category", incident.category.name)
                    put("priority", incident.priority.name)
                    put("status", incident.status.name)
                    put("dueAt", incident.dueAt.toString())
                },
                id = JsonPrimitive(incident.id.toString())
            )
        } catch (_: Exception) {
            null
        }
    }
    return FeatureCollection(features = features)
}
