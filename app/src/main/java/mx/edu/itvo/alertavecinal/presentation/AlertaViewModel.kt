package mx.edu.itvo.alertavecinal.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import mx.edu.itvo.alertavecinal.domain.*

sealed interface UiState {
    data object Loading : UiState
    data object SignedOut : UiState
    data class SignedIn(val uid: String) : UiState
}

sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data object ReportSaved : UiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class AlertaViewModel(
    private val session: SessionRepository,
    private val settings: PreferencesRepository,
    private val tracker: LocationTracker,
    private val createReport: CreateReportUseCase,
    private val nearby: GetNearbyIncidentsUseCase,
    private val inc: IncidentRepository,
    val photos: PhotoRepository,
    val configured: Boolean
) : ViewModel() {
    val sessionState = session.userId.map { uid ->
        if (uid == null) UiState.SignedOut else UiState.SignedIn(uid)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState.Loading)

    val preferences = settings.preferences.stateIn(
        viewModelScope, SharingStarted.Eagerly, UserPreferences()
    )
    val reports = combine(sessionState, preferences) { state, prefs -> state to prefs }
        .flatMapLatest { (state, prefs) ->
            val center = prefs.lastLocation
            if (state is UiState.SignedIn && center != null) nearby(center, prefs)
            else flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val mutableEvents = MutableSharedFlow<UiEvent>()
    val events = mutableEvents.asSharedFlow()
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    private val mutablePhoto = MutableStateFlow<String?>(null)
    val photo = mutablePhoto.asStateFlow()
    private val mutableDraftLocation = MutableStateFlow<Coordinates?>(null)
    val draftLocation = mutableDraftLocation.asStateFlow()

    fun authenticate(email: String, password: String, register: Boolean) = execute {
        require(email.isNotBlank() && password.length >= 6) {
            "Escribe un correo y una contraseña de al menos 6 caracteres."
        }
        session.authenticate(email, password, register)
    }

    fun signOut() {
        if (!busy.value) session.signOut()
    }

    fun locate(isDraft: Boolean = false) = execute {
        val location = tracker.currentLocation()
        settings.saveLocation(location)
        if (isDraft) mutableDraftLocation.value = location
    }

    fun updatePreferences(prefs: UserPreferences) = execute { settings.update(prefs) }

    fun selectPhoto(uri: String) = execute {
        val previous = mutablePhoto.value
        mutablePhoto.value = photos.compress(uri)
        previous?.let { photos.discardDraft(it) }
    }

    fun discardDraft() = execute {
        val previous = mutablePhoto.value
        mutablePhoto.value = null
        mutableDraftLocation.value = null
        previous?.let { photos.discardDraft(it) }
    }

    fun submit(title: String, description: String, category: Category) = execute {
        val location = checkNotNull(draftLocation.value) { "Obtén las coordenadas del reporte." }
        val photoPath = checkNotNull(photo.value) { "Agrega una fotografía del problema." }
        createReport(ReportDraft(title, description, category, location, photoPath))
        mutablePhoto.value = null
        mutableDraftLocation.value = null
        mutableEvents.emit(UiEvent.ReportSaved)
    }

    fun vote(reportId: String) = inc.observeMyVote(reportId)

    fun confirm(reportId: String) = execute { inc.confirm(reportId) }

    fun changeStatus(reportId: String, status: Status) = execute {
        inc.changeStatus(reportId, status)
    }

    private fun execute(action: suspend () -> Unit) {
        if (mutableBusy.value) return
        mutableBusy.value = true
        viewModelScope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (error: IllegalArgumentException) {
                mutableEvents.emit(UiEvent.Message(error.message ?: "Revisa los datos que escribiste."))
            } catch (error: IllegalStateException) {
                mutableEvents.emit(UiEvent.Message(error.message ?: "Inténtalo nuevamente."))
            } catch (error: Exception) {
                mutableEvents.emit(UiEvent.Message("No se pudo completar la operación. Revisa la conexión, los permisos y los datos."))
            } finally {
                mutableBusy.value = false
            }
        }
    }
}
