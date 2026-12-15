package incident.client.incidents.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import incident.client.resources.*
import incident.core.vehicles.VehicleResponse
import org.jetbrains.compose.resources.stringResource

/**
 * Brand, model and color of a vehicle as registered at the RDW.
 */
@Composable
fun VehicleDetails(
    vehicle: VehicleResponse,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        VehicleDetailRow(stringResource(Res.string.vehicle_brand), vehicle.brand)
        VehicleDetailRow(stringResource(Res.string.vehicle_model), vehicle.model)
        VehicleDetailRow(stringResource(Res.string.vehicle_color), vehicle.color)
    }
}

@Composable
private fun VehicleDetailRow(label: String, value: String?) {
    Row {
        Text(
            text = label,
            fontSize = 14.sp,
            color = Color(0xFF656D76),
            modifier = Modifier.width(64.dp)
        )
        Text(
            text = value ?: "–",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * One line for an incident in a list: a small license plate followed by e.g. "NISSAN QASHQAI · Grijs".
 */
@Composable
fun VehicleSummary(
    licensePlate: String,
    vehicle: VehicleResponse?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DutchLicensePlate(
            plate = licensePlate,
            size = PlateSize.Compact,
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = vehicle?.let { vehicleSummaryText(it) } ?: stringResource(Res.string.vehicle_unknown_short),
            fontSize = 13.sp,
            color = Color(0xFF656D76),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun vehicleSummaryText(vehicle: VehicleResponse): String {
    val brandAndModel = listOfNotNull(vehicle.brand, vehicle.model).joinToString(" ")
    return listOfNotNull(brandAndModel, vehicle.color).joinToString(" · ")
}

/**
 * The license plate of a car nuisance incident with the vehicle that was registered at the RDW
 * when it was reported, for the detail screens.
 */
@Composable
fun IncidentVehicleCard(
    licensePlate: String,
    vehicle: VehicleResponse?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 0.dp
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(Res.string.license_plate).uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6B7280),
                letterSpacing = 0.8.sp
            )

            DutchLicensePlate(
                plate = licensePlate,
                modifier = Modifier.width(240.dp)
            )

            if (vehicle != null) {
                VehicleDetails(vehicle)
            } else {
                Text(
                    text = stringResource(Res.string.vehicle_details_unknown),
                    fontSize = 13.sp,
                    color = Color(0xFF656D76)
                )
            }
        }
    }
}
