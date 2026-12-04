package mx.edu.itvo.alertavecinal.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
internal fun Login(configured: Boolean, busy: Boolean, authenticate: (String, String, Boolean) -> Unit) {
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
