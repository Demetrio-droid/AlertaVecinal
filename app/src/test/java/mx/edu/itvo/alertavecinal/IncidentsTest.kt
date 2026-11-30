package mx.edu.itvo.alertavecinal

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import mx.edu.itvo.alertavecinal.domain.*
import org.junit.Assert.*
import org.junit.Test

internal class FakeIncidents(var rows: List<IncidentReport> = emptyList()) : IncidentRepository {
    val saved = mutableListOf<ReportDraft>()

    override fun observe(center: Coordinates, radiusKm: Int) = flowOf(rows)
    override suspend fun queue(draft: ReportDraft) { saved.add(draft) }
    override fun observeMyVote(reportId: String) = flowOf(false)
    override suspend fun confirm(reportId: String) = Unit
    override suspend fun changeStatus(reportId: String, status: Status) = Unit
}

class IncidentsTest {
    private val center = Coordinates(17.06, -96.72)
    private val draft = ReportDraft("  Bache  ", "  Bache cerca de la esquina  ", Category.ROAD, center, "photo.jpg")

    @Test
    fun validReportTrimsTextAndQueuesOneDraft() = runTest {
        val repo = FakeIncidents()
        CreateReportUseCase(repo)(draft)
        assertEquals(draft.copy(title = "Bache", description = "Bache cerca de la esquina"), repo.saved.single())
    }

    @Test
    fun reportWithoutPhotoDoesNotReachRepository() = runTest {
        val repo = FakeIncidents()
        val result = runCatching { CreateReportUseCase(repo)(draft.copy(photoPath = "")) }
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertTrue(repo.saved.isEmpty())
    }

    @Test
    fun nearbyReportsApplyRadiusAndCategory() = runTest {
        fun report(id: String, category: Category, location: Coordinates) =
            IncidentReport(id, "owner", "Reporte", "Descripción", category, location, "photo.jpg", Status.PENDING, 1, false)

        val nearby = report("near", Category.ROAD, Coordinates(17.063, -96.72))
        val repo = FakeIncidents(listOf(
            report("far", Category.ROAD, Coordinates(17.30, -96.72)),
            report("other-category", Category.WATER, center),
            nearby
        ))
        val prefs = UserPreferences(radiusKm = 2, categories = setOf(Category.ROAD))
        assertEquals(listOf(nearby), GetNearbyIncidentsUseCase(repo)(center, prefs).first())
    }
}
