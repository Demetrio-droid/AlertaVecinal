package mx.edu.itvo.alertavecinal.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private enum class Screen { MAP, NEW, SETTINGS, DETAIL }

@Composable
internal fun AlertaApp(vm: AlertaViewModel) {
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
                                    Button(onClick = { screen = Screen.NEW }) {
                                        Text("Nuevo reporte")
                                    }
                                    OutlinedButton(onClick = { screen = Screen.SETTINGS }) {
                                        Text("Ajustes")
                                    }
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
private fun rememberOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) {
        checkNotNull(context.getSystemService(ConnectivityManager::class.java))
    }

    fun connected() = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    var online by remember { mutableStateOf(connected()) }

    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            override fun onLost(network: Network) {
                online = connected()
            }
        }

        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }

    return online
}