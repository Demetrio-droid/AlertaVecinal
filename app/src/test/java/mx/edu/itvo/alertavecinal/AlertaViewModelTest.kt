package mx.edu.itvo.alertavecinal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mx.edu.itvo.alertavecinal.domain.*
import mx.edu.itvo.alertavecinal.presentation.AlertaViewModel
import mx.edu.itvo.alertavecinal.presentation.UiEvent
import mx.edu.itvo.alertavecinal.presentation.UiState
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertaViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() { Dispatchers.setMain(dispatcher) }

    @After
    fun teardown() { Dispatchers.resetMain() }

    @Test
    fun loginUpdatesSessionAndDraftNeedsCoordinates() = runTest(dispatcher) {
        val session = object : SessionRepository {
            override val userId = MutableStateFlow<String?>(null)
            override suspend fun authenticate(email: String, password: String, register: Boolean) {
                userId.value = "user-a"
            }
            override fun signOut() { userId.value = null }
        }
        val preferences = object : PreferencesRepository {
            override val preferences = MutableStateFlow(UserPreferences())
            override suspend fun update(preferences: UserPreferences) { this.preferences.value = preferences }
            override suspend fun saveLocation(location: Coordinates) {
                preferences.value = preferences.value.copy(lastLocation = location)
            }
        }
        val tracker = object : LocationTracker {
            override suspend fun currentLocation() = Coordinates(17.06, -96.72)
        }
        val photos = object : PhotoRepository {
            override fun createCameraDestination() = ""
            override suspend fun compress(source: String) = source
            override suspend fun preview(photo: String, queued: Boolean) = photo
            override suspend fun discardDraft(path: String) = Unit
        }
        val repo = FakeIncidents()
        val vm = AlertaViewModel(session, preferences, tracker, CreateReportUseCase(repo),
            GetNearbyIncidentsUseCase(repo), repo, photos, true)
        val events = mutableListOf<UiEvent>()
        backgroundScope.launch { vm.events.collect { events.add(it) } }
        runCurrent()
        assertEquals(UiState.SignedOut, vm.sessionState.value)
        vm.authenticate("demo@example.com", "example", false)
        runCurrent()
        assertEquals(UiState.SignedIn("user-a"), vm.sessionState.value)
        vm.submit("Bache", "Bache en la esquina", Category.ROAD)
        runCurrent()
        assertEquals(UiEvent.Message("Obtén las coordenadas del reporte."), events.single())
        assertTrue(repo.saved.isEmpty())
    }
}
