package mx.edu.itvo.alertavecinal.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import mx.edu.itvo.alertavecinal.domain.*

@Composable
internal fun Settings(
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