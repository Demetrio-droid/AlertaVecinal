package mx.edu.itvo.alertavecinal.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import mx.edu.itvo.alertavecinal.BuildConfig
import mx.edu.itvo.alertavecinal.domain.*
import kotlin.math.cos

@Composable
internal fun Explore(
    prefs: UserPreferences,
    reports: List<IncidentReport>,
    online: Boolean,
    busy: Boolean,
    locate: () -> Unit,
    open: (IncidentReport) -> Unit
) {
    val center = prefs.lastLocation
    OutlinedButton(locate, enabled = !busy) { Text("Actualizar ubicación") }
    if (center == null) {
        Text("Obtén tu ubicación para ver las incidencias cercanas.")
        return
    }
    Text("Incidencias a ${prefs.radiusKm} km · ${reports.size}")
    Spacer(Modifier.height(8.dp))
    if (online && BuildConfig.MAPS_ENABLED) {
        StreetMap(center, prefs.radiusKm, reports, open)
    } else {
        OfflineMap(center, prefs.radiusKm, reports, open)
        Text("Mapa de proximidad · círculo central: tu ubicación")
    }
    if (reports.isEmpty()) Text("No hay reportes para estos filtros.")
    LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(reports, key = { it.id }) { report ->
            Card(onClick = { open(report) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(report.title, style = MaterialTheme.typography.titleMedium)
                    Text("${report.category.label} · ${report.status.label}")
                    if (report.waitingToSync) Text("Pendiente de sincronizar")
                }
            }
        }
    }
}

@Composable
private fun StreetMap(center: Coordinates, radius: Int, reports: List<IncidentReport>, open: (IncidentReport) -> Unit) {
    val point = LatLng(center.latitude, center.longitude)
    val zoom = when {
        radius <= 2 -> 15f
        radius <= 5 -> 13f
        radius <= 13 -> 12f
        else -> 10f
    }
    val cameraState = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(point, zoom) }
    GoogleMap(Modifier.fillMaxWidth().height(245.dp), cameraPositionState = cameraState) {
        reports.forEach { report ->
            key(report.id) {
                Marker(
                    state = rememberUpdatedMarkerState(LatLng(report.location.latitude, report.location.longitude)),
                    title = report.title,
                    snippet = "${report.category.label} · ${report.status.label}",
                    alpha = when (report.status) {
                        Status.PENDING -> 1f
                        Status.REVIEW -> 0.78f
                        Status.RESOLVED -> 0.55f
                    },
                    icon = BitmapDescriptorFactory.defaultMarker(report.category.ordinal * 62f),
                    onClick = { open(report); true }
                )
            }
        }
    }
    LaunchedEffect(point, zoom) {
        cameraState.move(CameraUpdateFactory.newLatLngZoom(point, zoom))
    }
}

@Composable
private fun OfflineMap(center: Coordinates, radius: Int, reports: List<IncidentReport>, open: (IncidentReport) -> Unit) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val primary = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth().height(205.dp)
        .background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp)) {
        Canvas(Modifier.matchParentSize()) {
            drawLine(grid, Offset(this.center.x, 0f), Offset(this.center.x, size.height))
            drawLine(grid, Offset(0f, this.center.y), Offset(size.width, this.center.y))
            drawCircle(primary, 5.dp.toPx())
        }
        val markerSize = 23.dp
        reports.forEach { report ->
            val wrapped = (report.location.longitude - center.longitude + 540) % 360 - 180
            val east = wrapped * 111.2 * cos(Math.toRadians(center.latitude))
            val north = (report.location.latitude - center.latitude) * 111.2
            val x = (0.5 + east / (2.0 * radius)).coerceIn(0.0, 1.0).toFloat()
            val y = (0.5 - north / (2.0 * radius)).coerceIn(0.0, 1.0).toFloat()
            val categoryColor = listOf(
                Color(0xFF993D00), Color(0xFF7441A0), Color(0xFF145DA0), Color(0xFF306C3C), Color(0xFF4A5159)
            )[report.category.ordinal]
            val border = when (report.status) {
                Status.PENDING -> Color(0xFFFFCA55)
                Status.REVIEW -> Color(0xFF89BEFF)
                Status.RESOLVED -> Color(0xFF75E0A4)
            }
            Box(
                Modifier.offset((maxWidth - markerSize) * x, (maxHeight - markerSize) * y)
                    .size(markerSize).background(categoryColor, CircleShape).border(2.dp, border, CircleShape)
                    .semantics { contentDescription = "${report.title}, ${report.status.label}" }
                    .clickable { open(report) },
                contentAlignment = Alignment.Center
            ) {
                Text(report.category.label.take(1), color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
