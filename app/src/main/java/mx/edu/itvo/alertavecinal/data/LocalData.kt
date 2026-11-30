package mx.edu.itvo.alertavecinal.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import mx.edu.itvo.alertavecinal.domain.*

@Entity(tableName = "incidents", indices = [Index("latitude"), Index(value = ["owner", "queued"])])
data class IncidentEntity(
    @PrimaryKey val id: String,
    val owner: String,
    val title: String,
    val description: String,
    val category: String,
    val latitude: Double,
    val longitude: Double,
    val photo: String,
    val status: String,
    val createdAt: Long,
    val queued: Boolean,
    val confirmations: Long = 0
) {
    fun toDomain() = IncidentReport(
        id, owner, title, description, Category.valueOf(category),
        Coordinates(latitude, longitude), photo, Status.valueOf(status), createdAt, queued, confirmations
    )
}

@Dao
abstract class IncidentDao {
    @Query("SELECT * FROM incidents WHERE latitude BETWEEN :south AND :north AND (queued = 0 OR owner = :uid)")
    abstract fun observe(south: Double, north: Double, uid: String): Flow<List<IncidentEntity>>

    @Query("SELECT * FROM incidents WHERE owner = :uid AND queued = 1 ORDER BY createdAt")
    abstract suspend fun pending(uid: String): List<IncidentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun store(row: IncidentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun storeAll(rows: List<IncidentEntity>)

    @Query("DELETE FROM incidents WHERE queued = 0 AND latitude BETWEEN :south AND :north")
    abstract suspend fun clearBand(south: Double, north: Double)

    @Query("DELETE FROM incidents WHERE id = :id AND queued = 1")
    abstract suspend fun finish(id: String)

    @Transaction
    open suspend fun refresh(south: Double, north: Double, rows: List<IncidentEntity>) {
        clearBand(south, north)
        storeAll(rows)
    }
}

@Database(entities = [IncidentEntity::class], version = 1, exportSchema = false)
abstract class IncidentDatabase : RoomDatabase() {
    abstract fun incidents(): IncidentDao
}

private val Context.dataStore by preferencesDataStore("alerta_preferences")

class LocalPreferences(private val context: Context) : PreferencesRepository {
    private val radius = intPreferencesKey("radius_km")
    private val categories = stringSetPreferencesKey("categories")
    private val dark = booleanPreferencesKey("dark")
    private val latitude = doublePreferencesKey("latitude")
    private val longitude = doublePreferencesKey("longitude")

    override val preferences = context.dataStore.data.map { data ->
        val lat = data[latitude]
        val lng = data[longitude]
        UserPreferences(
            radiusKm = data[radius] ?: 5,
            categories = data[categories]?.let { saved ->
                Category.entries.filter { it.name in saved }.toSet()
            } ?: Category.entries.toSet(),
            dark = data[dark] ?: false,
            lastLocation = if (lat != null && lng != null) Coordinates(lat, lng) else null
        )
    }

    override suspend fun update(preferences: UserPreferences) {
        context.dataStore.edit { data ->
            data[radius] = preferences.radiusKm.coerceIn(1, 25)
            data[categories] = preferences.categories.map { it.name }.toSet()
            data[dark] = preferences.dark
        }
    }

    override suspend fun saveLocation(location: Coordinates) {
        context.dataStore.edit { data ->
            data[latitude] = location.latitude
            data[longitude] = location.longitude
        }
    }
}
