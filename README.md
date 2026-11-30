# AlertaVecinal

Aplicación Android para registrar y consultar incidencias urbanas cercanas. El proyecto está escrito en Kotlin y las pantallas usan Jetpack Compose. El paquete de la aplicación es `mx.edu.itvo.alertavecinal`.

## 1. Abrir en Android Studio

1. Extrae todo el ZIP en una carpeta normal de Windows, por ejemplo `C:\Proyectos\AlertaVecinal`.
2. En Android Studio pulsa **Open** y selecciona la carpeta que contiene `settings.gradle.kts`.
3. Si Android Studio lo solicita, instala **Android SDK Platform 35** y **Android SDK Build-Tools 35.0.0** en **Tools > SDK Manager**. En **Settings > Build, Execution, Deployment > Build Tools > Gradle** selecciona un Gradle JDK compatible, como JDK 17 completo o el JDK 21 integrado si incluye el compilador de Java. El código se compila para JVM 17.
4. Espera la sincronización de Gradle. Usa un emulador con imagen **Google Play** o **Google APIs**, o conecta tu teléfono Android con depuración USB. Android 8.0 (API 26) es la versión mínima.
5. Para entrar con una cuenta y guardar fotos, completa una de las opciones del apartado siguiente. Después vuelve a sincronizar y pulsa **Run ▶**.

## 2. Configurar datos y mapa

### Opción A · Firebase en la nube para la entrega

1. Crea un proyecto en [Firebase Console](https://console.firebase.google.com/). Registra una app Android con el paquete `mx.edu.itvo.alertavecinal`. Descarga `google-services.json` y colócalo en `app/google-services.json`. Usa el archivo que corresponda al proyecto y al bucket configurados.
2. En **Authentication > Sign-in method** activa **Correo electrónico/contraseña**.
3. Crea una base de datos en **Firestore Database** y publica el contenido de `firestore.rules` en su pestaña **Rules**.
4. Crea el bucket en **Storage** y publica `storage.rules`. Firebase exige el plan Blaze para el bucket. Consulta la [documentación de Storage](https://firebase.google.com/docs/storage/android/start) antes de activar facturación. Vuelve a descargar el archivo de configuración si lo obtuviste antes de crear el bucket.
5. Verifica que `FIREBASE_EMULATOR_HOST` esté vacío o ausente en `secrets.properties`. Sincroniza y ejecuta otra vez. Crea dos cuentas de prueba y úsalas en dos dispositivos distintos del mismo proyecto Firebase.

### Opción B · Practicar en tu computadora con Firebase Emulator Suite

Este entorno permite probar el flujo en un entorno local. Para comprobar el uso de nube solicitado en la rúbrica, utiliza la opción A en la entrega.

1. Instala [Firebase CLI y los requisitos de Emulator Suite](https://firebase.google.com/docs/emulator-suite/install_and_configure). En la terminal del proyecto ejecuta:

   ```powershell
   firebase emulators:start --project demo-alertavecinal --only auth,firestore,storage
   ```

2. Crea `secrets.properties` en la raíz. Agrega `FIREBASE_EMULATOR_HOST=10.0.2.2`. La APK de depuración usa esa dirección para conectar un emulador de Android Studio con el servicio local de la PC. Puedes abrir dos emuladores Android y usar el mismo servicio.
3. Sincroniza Gradle y ejecuta la app. Crea las cuentas directamente desde la aplicación. La consola local normalmente abre en `http://127.0.0.1:4000`. Mantén la terminal del servidor abierta.
4. Si quieres conservar cuentas y datos entre sesiones, agrega `--import=./emulator-data --export-on-exit` después de haber creado un primer respaldo usando `--export-on-exit`.

### Mapa de calles

Para mostrar Google Maps en línea, activa **Maps SDK for Android** en Google Cloud, crea una clave de API y restríngela a ese SDK y al paquete Android con la huella SHA-1 de la firma utilizada. En PowerShell puedes obtener el SHA-1 de depuración mediante `./gradlew.bat signingReport`. Agrega `MAPS_API_KEY=TU_CLAVE` a `secrets.properties` y sincroniza. Consulta la [guía de configuración de Maps](https://developers.google.com/maps/documentation/android-sdk/config).

Al trabajar sin internet o sin una clave de Maps, la app dibuja un mapa de proximidad con marcadores que se pueden tocar. Usa las coordenadas de los reportes de Room y la última ubicación guardada en DataStore. Ese mapa muestra posiciones relativas y omite la cartografía de calles. Los colores de relleno indican la categoría y el borde distingue el estado. En el mapa de Google, el color indica la categoría y la opacidad distingue el estado.

## 3. Qué hace cada parte

| Paquete o componente | Responsabilidad |
| --- | --- |
| `domain` | Contiene modelos y contratos en Kotlin. Valida título, descripción y evidencia al crear un reporte. Calcula distancia y aplica el radio y las categorías al consultar. |
| `data/LocalData.kt` | Guarda los reportes y la cola de envío en Room. Guarda tema, radio, categorías y última ubicación con DataStore. |
| `data/CloudData.kt` | Maneja el acceso por correo, escucha Firestore, copia a Room los resultados de una franja de latitud, guarda la foto en Storage y aplica el flujo de voto y estado. |
| `data/DeviceData.kt` | Obtiene GPS, prepara archivos de cámara y comprime las fotos a JPEG. Conserva temporalmente las imágenes ya consultadas. |
| `presentation` | Muestra las pantallas con Compose, solicita permisos y envía acciones al ViewModel. El ViewModel devuelve estado por `StateFlow` y eventos de guardado o error. |
| `di` | Registra implementaciones y casos de uso en módulos Koin y los inyecta donde se necesitan. |

```mermaid
flowchart TD
    UI["Pantallas Compose"] --> VM["AlertaViewModel"]
    VM --> DOM["Casos de uso y contratos Kotlin"]
    DATA["Implementaciones de datos"] --> DOM
    KOIN["Módulos Koin"] --> VM
    KOIN --> DATA
    DATA --> LOCAL["Room y DataStore"]
    DATA --> CLOUD["Auth, Firestore y Storage"]
    DATA --> DEVICE["GPS, cámara y archivos"]
    WORK["WorkManager"] --> DATA
```

Cuando el usuario guarda un reporte, la app comprime la foto y guarda una fila local con un identificador único. WorkManager lee las filas pendientes al recuperar conexión. Sube el JPEG y luego publica el documento con el mismo identificador. Un segundo dispositivo recibe el cambio por el listener de Firestore. Los votos se guardan como `incidents/{reporte}/votes/{uid}`. Ese identificador y las reglas permiten una confirmación por usuario en cada reporte. Una transacción guarda el voto y suma uno al total que se muestra en el detalle. Solo el autor puede mover el reporte de Pendiente a En revisión y después a Resuelto.

## 4. Demostración y pruebas

Para la demostración usa incidencias de prueba, una foto de un objeto o espacio sin personas identificables, y evita publicar tu domicilio.

1. Inicia sesión en dos dispositivos con cuentas distintas. En ambos pulsa **Actualizar ubicación** y usa lugares cercanos entre sí. En el emulador, configura el punto GPS en **Extended controls > Location**.
2. En el dispositivo A crea un reporte con título, descripción, categoría, ubicación y una foto de cámara o galería. Muestra que aparece en B sin volver a abrir la pantalla.
3. En B confirma el reporte. Abre su detalle de nuevo y comprueba que el botón indica que ya lo confirmaste. En A cambia el estado a **En revisión** y **Resuelto**. Observa los cambios en B.
4. En A guarda un radio, filtros y el tema. Activa modo avión y comprueba que los reportes ya cargados siguen disponibles en el mapa de proximidad. Cierra y abre la app para comprobar que se conservan los ajustes.
5. Con GPS disponible, guarda un segundo reporte en modo avión. Debe indicar **Pendiente de sincronizar**. Si tu teléfono mantiene el Wi-Fi activo en modo avión, apágalo para esta prueba. Desactiva modo avión y comprueba que el reporte aparece en B. Para probar el caché de una fotografía, abre el detalle en línea antes de desconectar.
6. Ejecuta las pruebas en la terminal PowerShell de Android Studio:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest
   ```

   Hay cuatro pruebas. Dos cubren el guardado y la validación de un reporte, una aplica el filtro por distancia y categoría y otra comprueba el cambio de sesión y un mensaje de validación del ViewModel. El informe HTML aparece en `app/build/reports/tests/testDebugUnitTest/index.html`.

## 5. Publicar en GitHub desde Windows

1. Instala Git para Windows si `git --version` no responde. En GitHub crea un repositorio vacío llamado `AlertaVecinal`. Elige la visibilidad según cómo deba acceder el docente. Deja desmarcadas las opciones para iniciar con README, licencia o .gitignore. Este proyecto conserva sus commits por funcionalidad.
2. En la terminal de Android Studio corre los siguientes comandos. Cambia `TU_USUARIO` por tu nombre de usuario.

   ```powershell
   git status
   git log --oneline -8
   git remote add origin https://github.com/TU_USUARIO/AlertaVecinal.git
   git push -u origin main
   ```

3. Si Git Credential Manager abre el navegador, autentícate con tu cuenta. Si `git status` muestra que modificaste archivos del proyecto y quieres subir esos cambios, revisa primero `git status --short`, agrega los archivos específicos, crea un commit con `git commit -m "Describe tu cambio"` y ejecuta `git push`.
4. Abre el repositorio y comprueba que se ven el historial, el README, las reglas y `app/src`. `google-services.json`, `secrets.properties` y `local.properties` están excluidos por `.gitignore`. Comparte con el docente el enlace del repositorio y la demostración que hayas grabado.
