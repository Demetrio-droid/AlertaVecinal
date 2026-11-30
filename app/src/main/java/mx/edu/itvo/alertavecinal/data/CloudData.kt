package mx.edu.itvo.alertavecinal.data

import android.content.Context
import android.net.Uri
import androidx.work.*
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import mx.edu.itvo.alertavecinal.domain.*
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.util.UUID

class FirebaseServices(context: Context) {
    private val emulatorHost = mx.edu.itvo.alertavecinal.BuildConfig.FIREBASE_EMULATOR_HOST
        .takeIf { mx.edu.itvo.alertavecinal.BuildConfig.DEBUG && it.isNotBlank() }
    private val app = if (emulatorHost != null) {
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setApplicationId("1:123456789:android:1234567890abcdef")
                .setApiKey("AIzaSyDemoFirebaseEmulatorOnly000000000")
                .setProjectId("demo-alertavecinal")
                .setStorageBucket("demo-alertavecinal.appspot.com")
                .build(),
            "local-emulator"
        )
    } else FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }

    val configured = app != null
    val auth by lazy {
        app?.let { FirebaseAuth.getInstance(it) }?.apply { emulatorHost?.let { useEmulator(it, 9099) } }
    }
    val firestore by lazy {
        FirebaseFirestore.getInstance(checkNotNull(app)).apply {
            emulatorHost?.let { useEmulator(it, 8080) }
        }
    }
    val storage by lazy {
        FirebaseStorage.getInstance(checkNotNull(app)).apply {
            emulatorHost?.let { useEmulator(it, 9199) }
        }
    }
}

class FirebaseSession(private val cloud: FirebaseServices) : SessionRepository {
    override val userId: Flow<String?> = callbackFlow {
        val auth = cloud.auth
        if (auth == null) {
            trySend(null)
            close()
        } else {
            val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
            auth.addAuthStateListener(listener)
            awaitClose { auth.removeAuthStateListener(listener) }
        }
    }.distinctUntilChanged()

    override suspend fun authenticate(email: String, password: String, register: Boolean) {
        val auth = checkNotNull(cloud.auth) { "Agrega app/google-services.json y vuelve a ejecutar." }
        if (register) auth.createUserWithEmailAndPassword(email.trim(), password).await()
        else auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    override fun signOut() {
        cloud.auth?.signOut()
    }
}

private data class IncidentDto(
    val owner: String,
    val title: String,
    val description: String,
    val category: String,
    val latitude: Double,
    val longitude: Double,
    val photo: String,
    val status: String,
    val createdAt: Long,
    val confirmations: Long
) {
    fun toEntity(id: String) = IncidentEntity(
        id, owner, title, description, Category.valueOf(category).name,
        latitude, longitude, photo, Status.valueOf(status).name, createdAt, false, confirmations
    )

    fun fields(): Map<String, Any> = mapOf(
        "owner" to owner, "title" to title, "description" to description,
        "category" to category, "latitude" to latitude, "longitude" to longitude,
        "photo" to photo, "status" to status, "createdAt" to createdAt, "confirmations" to confirmations
    )
}

private fun DocumentSnapshot.toDto() = IncidentDto(
    owner = requireNotNull(getString("owner")),
    title = requireNotNull(getString("title")),
    description = requireNotNull(getString("description")),
    category = requireNotNull(getString("category")),
    latitude = requireNotNull(getDouble("latitude")),
    longitude = requireNotNull(getDouble("longitude")),
    photo = requireNotNull(getString("photo")),
    status = requireNotNull(getString("status")),
    createdAt = requireNotNull(getLong("createdAt")),
    confirmations = getLong("confirmations") ?: 0
)

private fun IncidentEntity.toDto(objectPath: String) = IncidentDto(
    owner, title, description, category, latitude, longitude, objectPath, status, createdAt, confirmations
)

class HybridIncidents(
    private val dao: IncidentDao,
    private val cloud: FirebaseServices,
    private val workManager: WorkManager
) : IncidentRepository {
    private val collection get() = cloud.firestore.collection("incidents")

    override fun observe(center: Coordinates, radiusKm: Int): Flow<List<IncidentReport>> = channelFlow {
        val uid = cloud.auth?.currentUser?.uid ?: return@channelFlow
        val delta = Math.toDegrees(radiusKm / 6371.0)
        val south = (center.latitude - delta).coerceAtLeast(-90.0)
        val north = (center.latitude + delta).coerceAtMost(90.0)
        launch { dao.observe(south, north, uid).collect { send(it.map(IncidentEntity::toDomain)) } }

        collection.whereGreaterThanOrEqualTo("latitude", south)
            .whereLessThanOrEqualTo("latitude", north)
            .snapshotsFromServer()
            .collect { snapshot ->
                val rows = snapshot.documents.mapNotNull { document ->
                    runCatching { document.toDto().toEntity(document.id) }.getOrNull()
                }
                dao.refresh(south, north, rows)
            }
    }

    private fun com.google.firebase.firestore.Query.snapshotsFromServer() = callbackFlow {
        val listener = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, _ ->
            if (snapshot != null && !snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()) {
                trySend(snapshot)
            }
        }
        awaitClose { listener.remove() }
    }.buffer(kotlinx.coroutines.channels.Channel.CONFLATED)

    override suspend fun queue(draft: ReportDraft) {
        val uid = requireUser()
        require(File(draft.photoPath).isFile) { "Selecciona de nuevo la fotografía." }
        dao.store(IncidentEntity(
            UUID.randomUUID().toString(), uid, draft.title, draft.description, draft.category.name,
            draft.location.latitude, draft.location.longitude, draft.photoPath,
            Status.PENDING.name, System.currentTimeMillis(), true
        ))
        schedule(uid)
    }

    fun schedule(uid: String) {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf("uid" to uid))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniqueWork("incident-upload-$uid", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private fun requireUser() = checkNotNull(cloud.auth?.currentUser?.uid) {
        "Inicia sesión para continuar."
    }

    private fun vote(reportId: String, uid: String) =
        collection.document(reportId).collection("votes").document(uid)

    override fun observeMyVote(reportId: String): Flow<Boolean> = callbackFlow {
        val uid = requireUser()
        val listener = vote(reportId, uid).addSnapshotListener { document, _ ->
            if (document != null) trySend(document.exists())
        }
        awaitClose { listener.remove() }
    }

    override suspend fun confirm(reportId: String) {
        val reference = vote(reportId, requireUser())
        cloud.firestore.runTransaction { transaction ->
            if (!transaction.get(reference).exists()) {
                transaction.set(reference, mapOf("confirmed" to true))
                transaction.update(collection.document(reportId), "confirmations", FieldValue.increment(1L))
            }
            Unit
        }.await()
    }

    override suspend fun changeStatus(reportId: String, status: Status) {
        collection.document(reportId).update("status", status.name).await()
    }

    suspend fun uploadPending(uid: String) {
        for (row in dao.pending(uid)) {
            if (cloud.auth?.currentUser?.uid != uid) return
            val document = collection.document(row.id)
            if (!document.get(Source.SERVER).await().exists()) {
                val objectPath = "evidence/$uid/${row.id}.jpg"
                val file = File(row.photo)
                val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
                cloud.storage.reference.child(objectPath).putFile(Uri.fromFile(file), metadata).await()
                document.set(row.toDto(objectPath).fields()).await()
            }
            dao.finish(row.id)
            File(row.photo).delete()
        }
    }
}

class UploadWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters), KoinComponent {
    private val repository: HybridIncidents by inject()

    override suspend fun doWork(): Result {
        val uid = inputData.getString("uid") ?: return Result.failure()
        return try {
            repository.uploadPending(uid)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.retry()
        }
    }
}
