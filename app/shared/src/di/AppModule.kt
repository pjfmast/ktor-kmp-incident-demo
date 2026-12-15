package incident.client.di

import incident.client.ai.data.AiApi
import incident.client.ai.data.AiRepository
import incident.client.ai.data.DefaultAiRepository
import incident.client.auth.data.AuthApi
import incident.client.auth.data.AuthRepository
import incident.client.auth.data.DefaultAuthRepository
import incident.client.auth.data.TokenPreferences
import incident.client.auth.data.TokenStore
import incident.client.auth.ui.LoginViewModel
import incident.client.auth.ui.RegisterViewModel
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.offline.Connectivity
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.offline.SyncManager
import incident.client.core.offline.SyncTrigger
import incident.client.core.platform.createHttpClient
import incident.client.core.platform.platformModule
import incident.client.incidents.data.DefaultIncidentRepository
import incident.client.incidents.data.DefaultVehicleRepository
import incident.client.incidents.data.IncidentApi
import incident.client.incidents.data.IncidentDataStore
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.data.OfflineIncidentRepository
import incident.client.incidents.data.VehicleApi
import incident.client.incidents.data.VehicleRepository
import incident.client.incidents.ui.DisplayNames
import incident.client.incidents.ui.MyIncidentDetailViewModel
import incident.client.incidents.ui.MyIncidentListViewModel
import incident.client.incidents.ui.ReportIncidentViewModel
import incident.client.management.ui.IncidentDetailViewModel
import incident.client.management.ui.IncidentManagementViewModel
import incident.client.statistics.ui.StatisticsViewModel
import incident.client.users.data.CachingUserRepository
import incident.client.users.data.DefaultUserRepository
import incident.client.users.data.UserApi
import incident.client.users.data.UserRepository
import incident.client.users.ui.UserManagementViewModel
import incident.client.users.ui.UserViewModel
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

/** Qualifier of the server-only [IncidentRepository], below the offline one. */
val REMOTE = named("remote")

/** Qualifier of the [incident.client.core.platform.KeyValueStore] holding the tokens. */
val USER_PREFS = named("user_prefs")

/** Qualifier of the [incident.client.core.platform.KeyValueStore] holding the selected incident. */
val INCIDENT_DATA = named("incident_data")

/** The backend address; each app passes its own (Android: res/values/config.xml). */
fun configModule(serverUrl: String) = module {
    single { ServerConfig(serverUrl) }
}

val networkModule = module {
    // the API client; the engine is chosen per platform (createHttpClient)
    single {
        createHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
    }
}

val dataModule = module {
    single<TokenStore> { TokenPreferences(get(USER_PREFS), get()) }
    singleOf(::SessionManager)
    single { IncidentDataStore(get(INCIDENT_DATA)) }
    single { DisplayNames() }
    single { AuthApi(get(), get(), get()) }
    single { UserApi(get(), get(), get()) }
    single { IncidentApi(get(), get(), get()) }
    single { VehicleApi(get(), get(), get()) }
    single { AiApi(get(), get(), get()) }
    singleOf(::DefaultAuthRepository) { bind<AuthRepository>() }
    // offline support: the local Room database (IncidentDatabase, from the platform module), what was
    // loaded and what still has to be sent; the repositories fall back on it without a connection
    single { LocalIncidentStore(get()) }
    single { Connectivity() }
    single { SyncTrigger() }
    single<IncidentRepository>(REMOTE) { DefaultIncidentRepository(get()) }
    single<IncidentRepository> { OfflineIncidentRepository(get(REMOTE), get(), get(), get(), get()) }
    single { SyncManager(get(REMOTE), get(), get(), get()) }
    single<UserRepository> { CachingUserRepository(DefaultUserRepository(get()), get(), get()) }
    singleOf(::DefaultVehicleRepository) { bind<VehicleRepository>() }
    singleOf(::DefaultAiRepository) { bind<AiRepository>() }
}

val viewModelModule = module {
    viewModel { LoginViewModel(get()) }
    viewModel { MyIncidentListViewModel(get(), get(), get(), get(), get(), get(), displayName()) }
    viewModel { MyIncidentDetailViewModel(get(), get()) }
    viewModel { RegisterViewModel(get()) }
    viewModel { ReportIncidentViewModel(get(), get(), get(), get()) }
    viewModel { UserViewModel(get()) }
    viewModel { UserManagementViewModel(get(), get())}
    viewModel { IncidentManagementViewModel(get(), get(), displayName()) }
    viewModel { IncidentDetailViewModel(get(), get(), get()) }
    viewModel { StatisticsViewModel(get(), get(), get()) }
}

// The name shown for a category, status or priority, e.g. "Verkeer"; searching uses it too
private fun Scope.displayName(): (Enum<*>) -> String {
    val names = get<DisplayNames>()
    return { value -> names(value) }
}

/** All Koin modules of the client, platform implementations included. */
fun appModules(serverUrl: String): List<Module> =
    listOf(platformModule, configModule(serverUrl), networkModule, dataModule, viewModelModule)

/**
 * Starts Koin once. Each app entry point calls this before showing the UI, with the address of the
 * backend; Android also passes `androidContext(...)` through [platformConfig].
 */
fun initKoin(serverUrl: String, platformConfig: KoinAppDeclaration = {}) {
    startKoin {
        platformConfig()
        modules(appModules(serverUrl))
    }
}
