package mx.edu.itvo.alertavecinal.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import mx.edu.itvo.alertavecinal.domain.*
import java.io.File

@Composable
internal fun NewReport(
    vm: AlertaViewModel,
    busy: Boolean,
    locate: () -> Unit,
    message: (String) -> Unit
) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(Category.ROAD) }
    var expanded by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val photo by vm.photo.collectAsStateWithLifecycle()
    val coordinates by vm.draftLocation.collectAsStateWithLifecycle()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.selectPhoto(uri.toString())
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) cameraUri?.let(vm::selectPhoto)
        cameraUri = null
    }
    val openCamera: () -> Unit = {
        try {
            val uri = vm.photos.createCameraDestination()
            cameraUri = uri
            camera.launch(Uri.parse(uri))
        } catch (_: Exception) {
            message("No hay una aplicación de cámara disponible.")
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else message("Concede el permiso de cámara o usa la galería.")
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Nuevo reporte", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Título") }, singleLine = true)
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Descripción") })
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text("Categoría · ${category.label}") }
            DropdownMenu(expanded, { expanded = false }) {
                Category.entries.forEach { item ->
                    DropdownMenuItem({ Text(item.label) }, {
                        category = item
                        expanded = false
                    })
                }
            }
        }
        OutlinedButton(locate, enabled = !busy) { Text("Obtener coordenadas GPS") }
        coordinates?.let { Text(String.format(java.util.Locale.US, "%.5f, %.5f", it.latitude, it.longitude)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                ) openCamera() else permission.launch(Manifest.permission.CAMERA)
            }, enabled = !busy) { Text("Cámara") }
            OutlinedButton({ gallery.launch("image/*") }, enabled = !busy) { Text("Galería") }
        }
        photo?.let {
            AsyncImage(File(it), "Fotografía del reporte", Modifier.fillMaxWidth().height(155.dp))
        }
        Button({ vm.submit(title, description, category) }, enabled = !busy) { Text("Guardar reporte") }
    }
}
