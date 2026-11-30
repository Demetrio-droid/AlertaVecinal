package mx.edu.itvo.alertavecinal.presentation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import mx.edu.itvo.alertavecinal.domain.*
import org.koin.androidx.compose.koinViewModel
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AlertaApp(koinViewModel()) }
    }
}

private enum class Screen { MAP, NEW, SETTINGS, DETAIL }

@Composable
private fun AlertaApp(vm: AlertaViewModel) {
    val preferences by vm.preferences.collectAsStateWithLifecycle()
    val session by vm.sessionState.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val reports by vm.reports.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val online = rememberOnline()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable { mutableStateOf(Screen.MAP) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val showMessage: (String) -> Unit = { message ->
        scope.launch { snackbar.showSnackbar(message) }
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.Message -> showMessage(event.text)
                UiEvent.ReportSaved -> {
                    screen = Screen.MAP
                    showMessage("Reporte guardado en el teléfono. Se sincronizará al tener conexión.")
                }
            }
        }
    }

    val locationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
    )
    var requestingDraftLocation by rememberSaveable { mutableStateOf(false) }
    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.values.any { it }) vm.locate(requestingDraftLocation)
        else showMessage("Concede el permiso de ubicación para obtener las coordenadas.")
    }
    fun locate(isDraft: Boolean) {
        if (locationPermissions.any {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }) vm.locate(isDraft)
        else {
            requestingDraftLocation = isDraft
            locationLauncher.launch(locationPermissions)
        }
    }

    MaterialTheme(
        colorScheme = if (preferences.dark) darkColorScheme(primary = Color(0xFF9EE6CB))
        else lightColorScheme(primary = Color(0xFF006B55), surface = Color(0xFFF6FAF7))
    ) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).systemBarsPadding().padding(16.dp)) {
                Text("AlertaVecinal", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (online) "Reportes de tu comunidad" else "Sin conexión · datos del teléfono",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                when (val current = session) {
                    UiState.Loading -> CircularProgressIndicator()
                    UiState.SignedOut -> Login(vm.configured, busy, vm::authenticate)
                    is UiState.SignedIn -> {
                        if (screen != Screen.MAP) {
                            val back = {
                                if (screen == Screen.NEW) vm.discardDraft()
                                screen = Screen.MAP
                            }
                            TextButton(onClick = back, enabled = !busy) { Text("Volver al mapa") }
                            androidx.activity.compose.BackHandler { if (!busy) back() }
                        }
                        when (screen) {
                            Screen.MAP -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { screen = Screen.NEW }) { Text("Nuevo reporte") }
                                    OutlinedButton(onClick = { screen = Screen.SETTINGS }) { Text("Ajustes") }
                                }
                                Explore(preferences, reports, online, busy, { locate(false) }) {
                                    selected = it.id
                                    screen = Screen.DETAIL
                                }
                            }
                            Screen.NEW -> NewReport(vm, busy, { locate(true) }, showMessage)
                            Screen.SETTINGS -> Settings(preferences, busy, vm::updatePreferences) {
                                selected = null
                                screen = Screen.MAP
                                vm.signOut()
                            }
                            Screen.DETAIL -> {
                                val report = reports.firstOrNull { it.id == selected }
                                if (report == null) {
                                    Text("El reporte no está en los resultados actuales.")
                                } else {
                                    ReportDetails(report, vm, current.uid, online, busy)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Login(configured: Boolean, busy: Boolean, authenticate: (String, String, Boolean) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Acceso a la comunidad", style = MaterialTheme.typography.titleLarge)
        if (!configured) Text("Para habilitar el acceso, agrega app/google-services.json y vuelve a ejecutar.")
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Correo") }, singleLine = true)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(),
            label = { Text("Contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button({ authenticate(email, password, false) }, enabled = configured && !busy) { Text("Iniciar sesión") }
        OutlinedButton({ authenticate(email, password, true) }, enabled = configured && !busy) { Text("Crear cuenta") }
    }
}

@Composable
private fun NewReport(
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

@Composable
private fun Settings(
    prefs: UserPreferences,
    busy: Boolean,
    save: (UserPreferences) -> Unit,
    signOut: () -> Unit
) {
    var radius by rememberSaveable(prefs.radiusKm) { mutableIntStateOf(prefs.radiusKm) }
    var dark by rememberSaveable(prefs.dark) { mutableStateOf(prefs.dark) }
    var selected by remember(prefs.categories) { mutableStateOf(prefs.categories) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("Ajustes", style = MaterialTheme.typography.titleLarge)
        Text("Radio de búsqueda · $radius km")
        Slider(radius.toFloat(), { radius = it.toInt() }, valueRange = 1f..25f, steps = 23)
        Text("Categorías visibles")
        Category.entries.forEach { category ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(category in selected, { checked ->
                    selected = if (checked) selected + category else selected - category
                })
                Text(category.label)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tema oscuro", Modifier.weight(1f))
            Switch(dark, { dark = it })
        }
        Button({ save(prefs.copy(radiusKm = radius, categories = selected, dark = dark)) }, enabled = !busy) {
            Text("Guardar preferencias")
        }
        TextButton(signOut, enabled = !busy) { Text("Cerrar sesión") }
    }
}

@Composable
private fun ReportDetails(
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

@Composable
private fun rememberOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { checkNotNull(context.getSystemService(ConnectivityManager::class.java)) }
    fun connected() = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    var online by remember { mutableStateOf(connected()) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            override fun onLost(network: Network) { online = connected() }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return online
}
