package mx.edu.itvo.alertavecinal.di

import android.app.Application
import androidx.room.Room
import androidx.work.WorkManager
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import mx.edu.itvo.alertavecinal.data.*
import mx.edu.itvo.alertavecinal.domain.*
import mx.edu.itvo.alertavecinal.presentation.AlertaViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.core.context.startKoin
import org.koin.dsl.module

private val cloudModule = module {
    single { FirebaseServices(androidContext()) }
    single<SessionRepository> { FirebaseSession(get()) }
    single<PhotoRepository> { PhotoFiles(androidContext(), get()) }
}

private val databaseModule = module {
    single { Room.databaseBuilder(androidContext(), IncidentDatabase::class.java, "incidents.db").build() }
    single { get<IncidentDatabase>().incidents() }
    single<PreferencesRepository> { LocalPreferences(androidContext()) }
    single { WorkManager.getInstance(androidContext()) }
}

private val locationModule = module {
    single<LocationTracker> { GpsTracker(LocationServices.getFusedLocationProviderClient(androidContext())) }
}

private val repositoryModule = module {
    single { HybridIncidents(get(), get(), get()) }
    single<IncidentRepository> { get<HybridIncidents>() }
    factory { CreateReportUseCase(get()) }
    factory { GetNearbyIncidentsUseCase(get()) }
    viewModel {
        AlertaViewModel(get(), get(), get(), get(), get(), get(), get(), get<FirebaseServices>().configured)
    }
}

class AlertaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val koin = startKoin {
            androidContext(this@AlertaApplication)
            modules(cloudModule, databaseModule, locationModule, repositoryModule)
        }.koin
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            koin.get<SessionRepository>().userId.collect { uid ->
                if (uid != null) koin.get<HybridIncidents>().schedule(uid)
            }
        }
    }
}
