package incident.android.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import incident.android.R
import incident.android.ui.icons.CloseIcon
import incident.android.ui.screens.management.PriorityChip
import incident.android.util.IncidentDisplayHelper.formatDateForDisplay
import incident.shared.incidents.Category
import incident.shared.incidents.IncidentResponse
import incident.shared.incidents.Priority
import incident.shared.incidents.Status
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraFit
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LocationIndicatorLayer
import org.maplibre.compose.location.*
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.DpPadding
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.Feature.Companion.getStringProperty
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.seconds

@Composable
fun IncidentMap(
    modifier: Modifier = Modifier,
    incidents: List<IncidentResponse>,
    locationState: LocationState = rememberIncidentLocationState(),
    selectedLocation: Pair<Double, Double>? = null,
    isLocationSelectionEnabled: Boolean = false,
    allowDetailNavigation: Boolean = false,
    onIncidentClick: (IncidentResponse) -> Unit = {},
    onLocationSelected: (Double, Double) -> Unit = { _, _ -> },
    onMapTouch: (Boolean) -> Unit = {}
) {
    val hasLocationPermission = locationState.permission is LocationPermission.Granted
    val userLocation = locationState.lastLocation?.position?.let { it.latitude to it.longitude }
    val settingsLauncher = rememberSystemSettingsLauncher()
    val incidentPositions = remember(incidents) {
        incidents.map { Position(longitude = it.longitude, latitude = it.latitude) }
    }

    var selectedIncident by remember { mutableStateOf<IncidentResponse?>(null) }

    // Incidents' source - recompute when incidents change
    val incidentsGeoJson = remember(
        incidents,
        incidents.map { it.id to it.latitude to it.longitude }
    ) {
        createIncidentsGeoJson(incidents).takeIf { it.features.isNotEmpty() }
            ?: FeatureCollection(features = listOf(
                Feature(
                    geometry = Point(Position(0.0, 0.0)),
                    properties = buildJsonObject { }
                )
            ))
    }

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri("https://tiles.openfreemap.org/styles/liberty"),
        initialCameraPosition = calculateInitialCamera(incidents, userLocation)
    ) {
        val incidentsSource = rememberGeoJsonSource(
            GeoJsonData.Features(incidentsGeoJson)
        )

        // Selected location source
        val selectedLocationSource = selectedLocation?.let { location ->
            val feature = Feature(
                geometry = Point(Position(longitude = location.second, latitude = location.first)),
                properties = buildJsonObject {}
            )
            val featureCollection = FeatureCollection(features = listOf(feature))
            rememberGeoJsonSource(GeoJsonData.Features(featureCollection))
        }

        // Incidents layers
        CircleLayer(
            id = "incidents-outer",
            source = incidentsSource,
            radius = const(10.dp),
            color = const(Color.Red),
            onClick = { features ->
                val feature = features.firstOrNull()
                val idString = feature?.getStringProperty("id")
                val id = idString?.toLongOrNull()

                if (id != null) {
                    incidents.find { it.id == id }?.let { incident ->
                        selectedIncident = incident
                    }
                }
                ClickResult.Consume
            }
        )

        CircleLayer(
            id = "incidents-inner",
            source = incidentsSource,
            radius = const(4.dp),
            color = const(Color.White)
        )

        // Selected location layers
        selectedLocationSource?.let { source ->
            CircleLayer(
                id = "selected-location-outer",
                source = source,
                radius = const(12.dp),
                color = const(Color(0xFF2196F3))
            )
            CircleLayer(
                id = "selected-location-inner",
                source = source,
                radius = const(6.dp),
                color = const(Color.White)
            )
        }

        // User location layer
        LocationIndicatorLayer(
            id = "user-location-indicator",
            locationState = locationState,
            onClick = {
                locationState.lastLocation?.position?.let { pos ->
                    if (isLocationSelectionEnabled) {
                        onLocationSelected(pos.latitude, pos.longitude)
                    }
                }
                ClickResult.Consume
            }
        )
    }

    LaunchedEffect(incidentPositions) {
        if (incidentPositions.isNotEmpty()) {
            val camera = mapState.cameraForCoordinates(
                coordinates = incidentPositions,
                fit = CameraFit(
                    fitPadding = DpPadding(
                        left = 48.dp,
                        top = 48.dp,
                        right = 48.dp,
                        bottom = 48.dp
                    )
                )
            )
            camera?.let {
                mapState.animateCamera(
                    it.copy(zoom = minOf(it.zoom, 15.0)).toCameraUpdate(),
                    CameraAnimation.Ease { duration = 0.5.seconds }
                )
            }
        }
    }

    LocationTrackingEffect(locationState = locationState) {
        if (previousLocation == null && incidents.isEmpty()) {
            mapState.animateCamera(
                CameraUpdate(center = currentLocation.position, zoom = 15.0),
                CameraAnimation.Ease { duration = 0.5.seconds }
            )
        }
    }

    LaunchedEffect(selectedLocation) {
        selectedLocation?.let { [latitude, longitude] ->
            mapState.animateCamera(
                CameraUpdate(
                    center = Position(longitude = longitude, latitude = latitude),
                    zoom = 15.0
                ),
                CameraAnimation.Ease { duration = 0.8.seconds }
            )
        }
    }

    val mapInteractions = remember(isLocationSelectionEnabled) {
        MapInteractions {
            callbacks {
                click {
                    onUnhandled { clickEvent ->
                        val position = clickEvent.position
                        if (position != null && isLocationSelectionEnabled) {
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

        if (!hasLocationPermission) {
            val permission = locationState.permission as? LocationPermission.NotGranted
            Card(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.location_permission_needed),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    when {
                        permission == null || permission.shouldShowRationale || permission.canRequest != false -> {
                            TextButton(onClick = locationState::requestPermission) {
                                Text(stringResource(R.string.grant_permission))
                            }
                        }

                        settingsLauncher.canOpenApplicationSettings -> {
                            TextButton(onClick = settingsLauncher::openApplicationSettings) {
                                Text(stringResource(R.string.open_settings))
                            }
                        }
                    }
                }
            }
        }

        selectedIncident?.let { incident ->
            IncidentInfoCard(
                incident = incident,
                allowDetailNavigation = allowDetailNavigation,
                onClose = {
                    selectedIncident = null
                },
                onNavigateToDetails = {
                    onIncidentClick(incident)
                    selectedIncident = null
                }
            )
        }
    }
}

@Composable
fun rememberIncidentLocationState(): LocationState = rememberLocationState(
    provider = rememberDefaultLocationProvider(),
    headingProvider = rememberDefaultHeadingProvider()
)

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
                            text = formatCategory(incident.category),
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
                            contentDescription = "Close",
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
                        text = stringResource(R.string.go_to_details),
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
            text = status.name,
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
            text = priority.name,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}


// ---------------------- UTILITY FUNCTIONS ----------------------

private fun createIncidentsGeoJson(incidents: List<IncidentResponse>): FeatureCollection<Point, JsonObject?> {
    val features = incidents.mapNotNull { incident ->
        try {
            Feature(
                geometry = Point(Position(incident.longitude, incident.latitude)),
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

private fun formatCategory(category: Category): String {
    return category.name.lowercase().replaceFirstChar { it.uppercase() }
}

private fun calculateInitialCamera(
    incidents: List<IncidentResponse>,
    userLocation: Pair<Double, Double>?
): CameraPosition {
    if (incidents.isEmpty()) {
        return if (userLocation != null) {
            CameraPosition(
                center = Position(longitude = userLocation.second, latitude = userLocation.first),
                zoom = 15.0
            )
        } else {
            CameraPosition(
                center = Position(longitude = 5.0, latitude = 52.0),
                zoom = 7.0
            )
        }
    }

    val centerLat = (incidents.minOf { it.latitude } + incidents.maxOf { it.latitude }) / 2
    val centerLon = (incidents.minOf { it.longitude } + incidents.maxOf { it.longitude }) / 2

    return CameraPosition(
        center = Position(longitude = centerLon, latitude = centerLat),
        zoom = 15.0
    )
}