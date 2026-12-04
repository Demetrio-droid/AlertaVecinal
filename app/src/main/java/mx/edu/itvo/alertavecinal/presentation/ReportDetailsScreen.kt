package mx.edu.itvo.alertavecinal.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import mx.edu.itvo.alertavecinal.domain.*
import java.io.File

@Composable
internal fun ReportDetails(
    report: IncidentReport,
    vm: AlertaViewModel,
    uid: String,
    online: Boolean,
    busy: Boolean
) {
    val voteFlow = remember(report.id, report.waitingToSync, uid) {
        if (report.waitingToSync) kotlinx.coroutines.flow.flowOf(false) else vm.vote(report.id)
    }
    val voted by voteFlow.collectAsStateWithLifecycle(initialValue = false)
    val image by produceState<File?>(null, report.photo, report.waitingToSync, online) {
        value = try {
            vm.photos.preview(report.photo, report.waitingToSync)?.let(::File)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(report.title, style = MaterialTheme.typography.headlineSmall)
        Text("${report.category.label} · ${report.status.label}")
        if (report.waitingToSync) Text("Pendiente de sincronizar")
        Text(report.description)
        if (image == null) Text("Fotografía no disponible en el dispositivo.")
        else AsyncImage(image, "Evidencia del reporte", Modifier.fillMaxWidth().height(210.dp))
        if (!report.waitingToSync) {
            Text("Confirmaciones de la comunidad · ${report.confirmations}")
            Button({ vm.confirm(report.id) }, enabled = online && !busy && !voted) {
                Text(if (voted) "Ya confirmaste este reporte" else "Confirmar incidencia")
            }
            val following = when (report.status) {
                Status.PENDING -> Status.REVIEW
                Status.REVIEW -> Status.RESOLVED
                Status.RESOLVED -> null
            }
            if (report.owner == uid && following != null) {
                OutlinedButton({ vm.changeStatus(report.id, following) }, enabled = online && !busy) {
                    Text("Cambiar a ${following.label}")
                }
            }
        }
    }
}