package com.peppeosmio.lockate.di

import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import com.google.android.gms.location.LocationServices
import com.peppeosmio.lockate.AppDatabase
import com.peppeosmio.lockate.android_service.HealthNotifier
import com.peppeosmio.lockate.android_service.PlaceNotifier
import com.peppeosmio.lockate.dao.AnonymousGroupDao
import com.peppeosmio.lockate.dao.ConnectionDao
import com.peppeosmio.lockate.data.apiJson
import com.peppeosmio.lockate.platform_service.ActivityService
import com.peppeosmio.lockate.platform_service.AppIconService
import com.peppeosmio.lockate.platform_service.BatteryService
import com.peppeosmio.lockate.platform_service.ConnectivityService
import com.peppeosmio.lockate.platform_service.DeviceOrientationService
import com.peppeosmio.lockate.platform_service.FirebasePushTokenSource
import com.peppeosmio.lockate.platform_service.KeyStoreService
import com.peppeosmio.lockate.platform_service.LanguageService
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.platform_service.PushTokenSource
import com.peppeosmio.lockate.platform_service.WakeLockService
import com.peppeosmio.lockate.service.AppearanceService
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.service.PlaceSearchService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.anonymous_group.PayloadCodec
import com.peppeosmio.lockate.service.crypto.CryptoService
import com.peppeosmio.lockate.service.dataStore
import com.peppeosmio.lockate.service.geofence.NotificationTaps
import com.peppeosmio.lockate.service.health.HealthCheck
import com.peppeosmio.lockate.service.invite.LinkInviteCodec
import com.peppeosmio.lockate.service.invite.LinkInviteService
import com.peppeosmio.lockate.service.location.PositionProvider
import com.peppeosmio.lockate.service.location.STILL_FIX_INTERVAL_MILLIS
import com.peppeosmio.lockate.service.push.PushRegistrationService
import com.peppeosmio.lockate.service.version.apiCompatibility
import com.peppeosmio.lockate.utils.SendLoopLog
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.sse.SSE
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private val httpLogger =
    object : Logger {
        override fun log(message: String) {
            Log.d("HttpLogging", message)
        }
    }

// The member token and the API key are secrets: anyone reading logcat could use them
internal fun HttpClientConfig<*>.installHttpLogging(logger: Logger) {
    install(Logging) {
        this.logger = logger
        sanitizeHeader { it == HttpHeaders.Authorization || it == "X-API-KEY" }
    }
}

val appModule = module {

    // Singleton AppDatabase
    single<AppDatabase> {
        Room.databaseBuilder(
                androidContext(),
                AppDatabase::class.java,
                "lockate.db",
            )
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.Migration7To8(get()))
            .build()
    }

    // DAO from the database
    single<AnonymousGroupDao> {
        get<AppDatabase>().anonymousGroupDao()
    }

    single<ConnectionDao> {
        get<AppDatabase>().connectionSettingsDao()
    }

    // Ktor HttpClient
    single<HttpClient> {
        HttpClient(OkHttp) {
            engine {
                config {
                    // the SSE heartbeats come every 15 s
                    readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
            install(SSE)
            // no default: OkHttp's callTimeout would also cut the SSE streams, so each request
            // that needs a deadline sets its own
            install(HttpTimeout)

            install(ContentNegotiation) {
                json(apiJson)
            }

            installHttpLogging(httpLogger)
        }
    }

    single<KeyStoreService> {
        KeyStoreService()
    }

    single<ConnectionService> {
        ConnectionService(
            context = androidContext(),
            httpClient = get(),
            connectionDao = get(),
            keyStoreService = get(),
        )
    }

    single<MapStyleService> {
        MapStyleService(context = androidContext(), httpClient = get())
    }

    single<AppIconService> { AppIconService(androidContext()) }
    single<LanguageService> { LanguageService(androidContext()) }

    single<AppearanceService> {
        AppearanceService(context = androidContext(), appIconService = get())
    }

    single<PlaceSearchService> {
        PlaceSearchService(context = androidContext(), httpClient = get())
    }

    single<CryptoService> {
        CryptoService()
    }

    single<PayloadCodec> {
        PayloadCodec(cryptoService = get())
    }

    single<PermissionsService> {
        PermissionsService(context = androidContext())
    }

    single<SendLoopLog> {
        SendLoopLog(File(androidContext().getExternalFilesDir(null), "send-loop.log"))
    }

    single<ConnectivityService> {
        ConnectivityService(context = androidContext())
    }

    single<LocationService> {
        LocationService(
            context = androidContext(),
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(androidContext()),
            permissionsService = get<PermissionsService>(),
            sendLoopLog = get<SendLoopLog>(),
        )
    }

    single<ActivityService> {
        ActivityService(
            context = androidContext(),
            permissionsService = get(),
            sendLoopLog = get(),
        )
    }

    single<PositionProvider> {
        val locationService = get<LocationService>()
        val activityService = get<ActivityService>()
        PositionProvider(
            gpsFixes = locationService::getLocationUpdates,
            stillFixes = { locationService.getStillLocationUpdates(STILL_FIX_INTERVAL_MILLIS) },
            passiveFixes = locationService::getPassiveLocationUpdates,
            activities = activityService::getActivityUpdates,
            freshFix = locationService::requestFreshFix,
        )
    }

    single<DeviceOrientationService> {
        DeviceOrientationService(
            context = androidContext(),
            fusedOrientationProviderClient =
                LocationServices.getFusedOrientationProviderClient(androidContext()),
        )
    }

    single<AnonymousGroupService> {
        AnonymousGroupService(
            anonymousGroupDao = get(),
            cryptoService = get(),
            connectionService = get(),
            httpClient = get(),
            locationService = get(),
            positionProvider = get(),
            connectivityService = get(),
            keyStoreService = get(),
            payloadCodec = get(),
            sendLoopLog = get(),
            wakeLockService = get(),
            batteryService = get(),
        )
    }

    single<BatteryService> { BatteryService(androidContext()) }

    single<WakeLockService> { WakeLockService(androidContext()) }

    single<PushTokenSource> { FirebasePushTokenSource() }

    single<PlaceNotifier> { PlaceNotifier(androidContext()) }
    single<NotificationTaps> { NotificationTaps() }

    single<HealthNotifier> { HealthNotifier(androidContext()) }

    single<HealthCheck> {
        val anonymousGroupDao = get<AnonymousGroupDao>()
        val anonymousGroupService = get<AnonymousGroupService>()
        val connectionService = get<ConnectionService>()
        val healthNotifier = get<HealthNotifier>()
        val dataStore = androidContext().dataStore
        HealthCheck(
            listGroups = {
                anonymousGroupDao.listMemberAGs().map {
                    HealthCheck.Group(it.connectionId, it.internalId)
                }
            },
            compatibility = { connectionId ->
                try {
                    val connection = connectionService.getConnectionSettingsById(connectionId)
                    apiCompatibility(
                        connectionService.getServerVersion(connection.url, connection.apiKey)?.apis
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            },
            verify = { group ->
                // marks the group itself when we were removed or it was deleted
                try {
                    anonymousGroupService.verifyMemberAuth(
                        group.connectionId,
                        group.anonymousGroupInternalId,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("HealthCheck", "Can't verify group ${group.anonymousGroupInternalId}", e)
                }
            },
            registerPushes = { get<PushRegistrationService>().registerAll() },
            state =
                object : HealthCheck.State {
                    private fun incompatibleKey(connectionId: Long) =
                        booleanPreferencesKey("health_incompatible_$connectionId")

                    override suspend fun incompatibleNotified(connectionId: Long) =
                        dataStore.data.first()[incompatibleKey(connectionId)] ?: false

                    override suspend fun setIncompatibleNotified(
                        connectionId: Long,
                        notified: Boolean,
                    ) {
                        dataStore.edit { it[incompatibleKey(connectionId)] = notified }
                    }
                },
            notifyIncompatible = { connectionId, compatibility ->
                healthNotifier.showIncompatible(
                    connectionId,
                    connectionService.getConnectionSettingsById(connectionId).name,
                    compatibility,
                )
            },
            clearIncompatible = { healthNotifier.clearIncompatible(it) },
        )
    }

    single<PushRegistrationService> {
        PushRegistrationService(
            anonymousGroupDao = get(),
            connectionService = get(),
            keyStoreService = get(),
            httpClient = get(),
            pushTokenSource = get(),
            sendLoopLog = get(),
        )
    }

    single<LinkInviteCodec> { LinkInviteCodec(cryptoService = get()) }

    single<LinkInviteService> {
        LinkInviteService(
            anonymousGroupService = get(),
            connectionService = get(),
            httpClient = get(),
            cryptoService = get(),
            codec = get(),
        )
    }
}
