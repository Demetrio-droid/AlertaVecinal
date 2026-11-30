package mx.edu.itvo.alertavecinal.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.*

enum class Category(val label: String) {
    ROAD("Vialidad"), LIGHT("Alumbrado"), WATER("Agua"), WASTE("Residuos"), OTHER("Otros")
}

enum class Status(val label: String) {
    PENDING("Pendiente"), REVIEW("En revisión"), RESOLVED("Resuelto")
}

data class Coordinates(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }

    fun distanceKm(other: Coordinates): Double {
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)
        val deltaLongitude = Math.toRadians(other.longitude - longitude)
        val a = sin((lat2 - lat1) / 2).pow(2) +
            cos(lat1) * cos(lat2) * sin(deltaLongitude / 2).pow(2)
        return 6371 * 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

data class UserPreferences(
    val radiusKm: Int = 5,
    val categories: Set<Category> = Category.entries.toSet(),
    val dark: Boolean = false,
    val lastLocation: Coordinates? = null
)

data class ReportDraft(
    val title: String,
    val description: String,
    val category: Category,
    val location: Coordinates,
    val photoPath: String
)

data class IncidentReport(
    val id: String,
    val owner: String,
    val title: String,
    val description: String,
    val category: Category,
    val location: Coordinates,
    val photo: String,
    val status: Status,
    val createdAt: Long,
    val waitingToSync: Boolean,
    val confirmations: Long = 0
)

interface IncidentRepository {
    fun observe(center: Coordinates, radiusKm: Int): Flow<List<IncidentReport>>
    suspend fun queue(draft: ReportDraft)
    fun observeMyVote(reportId: String): Flow<Boolean>
    suspend fun confirm(reportId: String)
    suspend fun changeStatus(reportId: String, status: Status)
}

interface PreferencesRepository {
    val preferences: Flow<UserPreferences>
    suspend fun update(preferences: UserPreferences)
    suspend fun saveLocation(location: Coordinates)
}

interface SessionRepository {
    val userId: Flow<String?>
    suspend fun authenticate(email: String, password: String, register: Boolean)
    fun signOut()
}

interface LocationTracker {
    suspend fun currentLocation(): Coordinates
}

interface PhotoRepository {
    fun createCameraDestination(): String
    suspend fun compress(source: String): String
    suspend fun preview(photo: String, queued: Boolean): String?
    suspend fun discardDraft(path: String)
}

class CreateReportUseCase(private val repository: IncidentRepository) {
    suspend operator fun invoke(draft: ReportDraft) {
        val title = draft.title.trim()
        val description = draft.description.trim()
        require(title.length in 4..80) { "El título debe tener entre 4 y 80 caracteres." }
        require(description.length in 10..500) { "La descripción debe tener entre 10 y 500 caracteres." }
        require(draft.photoPath.isNotBlank()) { "Agrega una fotografía del problema." }
        repository.queue(draft.copy(title = title, description = description))
    }
}

class GetNearbyIncidentsUseCase(private val repository: IncidentRepository) {
    operator fun invoke(center: Coordinates, preferences: UserPreferences): Flow<List<IncidentReport>> =
        repository.observe(center, preferences.radiusKm).map { reports ->
            reports.filter { report ->
                report.category in preferences.categories &&
                    center.distanceKm(report.location) <= preferences.radiusKm
            }.sortedByDescending { it.createdAt }
        }
}
