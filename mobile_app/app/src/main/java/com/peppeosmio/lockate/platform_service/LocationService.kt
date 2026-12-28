package com.peppeosmio.lockate.platform_service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.LocationSettingsResponse
import com.google.android.gms.location.Priority
import com.google.android.gms.location.SettingsClient
import com.google.android.gms.tasks.Task
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.exceptions.LocationDisabledException
import com.peppeosmio.lockate.exceptions.NoPermissionException
import com.peppeosmio.lockate.service.ConfigSettings
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.service.dataStore
import com.peppeosmio.lockate.utils.SendLoopLog
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Suspends until [condition] holds. Checks it once immediately, and otherwise re-evaluates it on
 * every emission of [signal], returning on the first emission after which it holds. [signal] is
 * only collected when the initial check fails, so a callback-backed flow isn't registered
 * needlessly.
 */
internal suspend fun awaitSignal(signal: Flow<Unit>, condition: suspend () -> Boolean) {
    if (condition()) return
    signal.first { condition() }
}

// our own position on the map moves smoothly
private const val MAP_FIX_INTERVAL_MILLIS = 2_000L

/**
 * How often the GPS looks for a fix: a car makes the 25 m between two posts in about 2 s, on foot
 * they take some 20 s, and a fix every 10 s also confirms a place crossing soon. Still is the
 * moment we stop, when one fix is wanted soon. Unknown starts at this pace, then follows
 * [UnknownActivityPace].
 */
internal fun fixIntervalMillis(activity: UserActivity): Long =
    when (activity) {
        UserActivity.InVehicle,
        UserActivity.OnBicycle,
        UserActivity.Still -> 2_000L
        UserActivity.Unknown -> UnknownActivityPace.FAST_INTERVAL_MILLIS
        UserActivity.OnFoot -> 10_000L
    }

class LocationService(
    private val context: Context,
    private val fusedLocationClient: FusedLocationProviderClient,
    private val permissionsService: PermissionsService,
    private val sendLoopLog: SendLoopLog,
) {

    // A collector that falls behind gets the newest fix, and doesn't make tryEmit drop it for the
    // other send loops too
    private val _locationFixes =
        MutableSharedFlow<LocationFix>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    // The fixes of the send loops' request and of the map, for getPassiveLocationUpdates: the still
    // mode only remembers them. One flow, not a merge of two: a collector started undispatched is
    // subscribed when launch returns, so it misses no fix that comes right after.
    private val _passiveFixes =
        MutableSharedFlow<LocationFix>(
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    // Plain fields are enough: only the synchronized onCollectorAdded, onCollectorRemoved and onFix
    // change them.
    private var activeCollectors = 0
    private var locationCallback: LocationCallback? = null
    private var requestedActivity: UserActivity? = null
    private var requestedIntervalMillis = 0L
    private var unknownPace = UnknownActivityPace()

    private fun checkPermissions() {
        if (
            permissionsService.isPermissionDenied(Manifest.permission.ACCESS_COARSE_LOCATION) ||
                permissionsService.isPermissionDenied(Manifest.permission.ACCESS_FINE_LOCATION)
        ) {
            throw NoPermissionException(
                "${Manifest.permission.ACCESS_COARSE_LOCATION} or ${Manifest.permission.ACCESS_FINE_LOCATION}"
            )
        }
        if (permissionsService.isPermissionDenied(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            throw NoPermissionException(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                permissionsService.isPermissionDenied(
                    Manifest.permission.FOREGROUND_SERVICE_LOCATION
                )
        ) {
            throw NoPermissionException(Manifest.permission.FOREGROUND_SERVICE_LOCATION)
        }
    }

    private suspend fun checkLocationEnabled(): Unit = suspendCancellableCoroutine { cont ->
        val builder = LocationSettingsRequest.Builder()
        val client: SettingsClient = LocationServices.getSettingsClient(context)
        val task: Task<LocationSettingsResponse> = client.checkLocationSettings(builder.build())
        task.addOnSuccessListener {
            if (it == null) {
                cont.resumeWithException(LocationDisabledException())
            } else {
                val isLocationUsable = it.locationSettingsStates?.isLocationUsable
                if (isLocationUsable == null || !isLocationUsable) {
                    cont.resumeWithException(LocationDisabledException())
                } else {
                    cont.resume(Unit) { _, _, _ -> }
                }
            }
        }
        task.addOnFailureListener { e ->
            cont.resumeWithException(e)
        }
    }

    suspend fun checkPermissionsAndLocationEnabled(): Unit {
        checkPermissions()
        checkLocationEnabled()
    }

    private fun locationEnabledChanges(): Flow<Unit> = callbackFlow {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    trySend(Unit)
                }
            }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        awaitClose { context.unregisterReceiver(receiver) }
    }

    suspend fun awaitLocationEnabled() =
        awaitSignal(locationEnabledChanges()) {
            runCatching { checkPermissionsAndLocationEnabled() }.isSuccess
        }

    suspend fun awaitLocationDisabled() =
        awaitSignal(locationEnabledChanges()) {
            runCatching { checkPermissionsAndLocationEnabled() }.isFailure
        }

    /**
     * The fixes of one shared high-accuracy request, all of them: how far apart the posts are is up
     * to the send loops, and the geofence tracker needs the ones in between. The phone has one
     * [activity], so the collectors differ only for the moment it changes, and the last one to come
     * sets the request.
     */
    @Throws
    fun getLocationUpdates(activity: UserActivity): Flow<LocationFix> = flow {
        onCollectorAdded(activity)
        try {
            emitAll(_locationFixes)
        } finally {
            onCollectorRemoved()
        }
    }

    /**
     * Our position every 2 s from a request of its own, for the map on screen and to answer who
     * asks for it: the send loops keep the pace of [getLocationUpdates], so neither makes us send
     * faster.
     */
    fun getMapLocationUpdates(): Flow<LocationFix> = callbackFlow {
        val callback =
            object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { loc ->
                        val fix = loc.toFix()
                        _passiveFixes.tryEmit(fix)
                        trySend(fix)
                    }
                }
            }
        try {
            fusedLocationClient.requestLocationUpdates(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, MAP_FIX_INTERVAL_MILLIS)
                    .build(),
                callback,
                Looper.getMainLooper(),
            )
        } catch (e: SecurityException) {
            throw NoPermissionException("")
        }
        awaitClose { fusedLocationClient.removeLocationUpdates(callback) }
    }

    /** The fixes requested by the other collectors and the map, without turning the GPS on */
    fun getPassiveLocationUpdates(): Flow<LocationFix> = _passiveFixes

    @Synchronized
    private fun onCollectorAdded(activity: UserActivity) {
        if (activeCollectors == 0) {
            startLocationUpdates(activity)
        } else if (activity != requestedActivity) {
            try {
                requestUpdates(activity)
            } catch (e: NoPermissionException) {
                // the permission was revoked: the old request is dead, and the send loops find out
                // from awaitLocationDisabled
            }
        }
        activeCollectors++
    }

    @Synchronized
    private fun onCollectorRemoved() {
        activeCollectors--
        if (activeCollectors == 0) stopLocationUpdates()
    }

    @Synchronized
    private fun onFix(loc: Location) {
        val fix = loc.toFix()
        _locationFixes.tryEmit(fix)
        _passiveFixes.tryEmit(fix)
        // not Unknown also when the last collector left before this fix came
        if (requestedActivity != UserActivity.Unknown) return
        val intervalMillis = unknownPace.intervalAfter(fix)
        if (intervalMillis == requestedIntervalMillis) return
        try {
            requestUpdates(UserActivity.Unknown, intervalMillis)
        } catch (e: NoPermissionException) {
            // as in onCollectorAdded
        }
    }

    @Throws(NoPermissionException::class)
    private fun requestUpdates(
        activity: UserActivity,
        intervalMillis: Long = fixIntervalMillis(activity),
    ) {
        if (activity != requestedActivity) unknownPace = UnknownActivityPace()
        requestedActivity = activity
        requestedIntervalMillis = intervalMillis
        sendLoopLog.log("gps on activity=$activity interval=${intervalMillis / 1000}s")
        try {
            // on the same callback Fused replaces the request
            fusedLocationClient.requestLocationUpdates(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis).build(),
                locationCallback!!,
                Looper.getMainLooper(),
            )
        } catch (e: SecurityException) {
            throw NoPermissionException("")
        }
    }

    @Throws(NoPermissionException::class)
    private fun startLocationUpdates(activity: UserActivity) {
        locationCallback =
            object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let(::onFix)
                }
            }
        try {
            requestUpdates(activity)
        } catch (e: NoPermissionException) {
            locationCallback = null
            throw e
        }
    }

    private fun stopLocationUpdates() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
        }
        locationCallback = null
        requestedActivity = null
        sendLoopLog.log("gps off")
    }

    suspend fun getCurrentLocation(): Coordinates? {
        Log.i("", "Getting current location")
        checkPermissions()
        checkLocationEnabled()
        return try {
            suspendCancellableCoroutine { cont ->
                fusedLocationClient
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    .addOnSuccessListener { coordinates ->
                        val location = coordinates?.let {
                            Coordinates(it.latitude, it.longitude)
                        }
                        cont.resume(location) { _, _, _ -> }
                    }
                    .addOnFailureListener { e ->
                        cont.resumeWithException(e)
                    }
            }
        } catch (e: SecurityException) {
            throw NoPermissionException("")
        }
    }

    suspend fun getLastLocation(): Coordinates? {
        Log.i("", "Getting last location")
        try {
            val coordinatesBytes =
                (context.dataStore.data
                    .map {
                        it[ConfigSettings.LAST_MAP_LOCATION]
                    }
                    .first()
                    ?.let {
                        Base64.decode(it)
                    }) ?: return null
            return Coordinates.fromByteArray(coordinatesBytes)
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }
}

private fun Location.toFix() =
    LocationFix(
        coordinates = Coordinates(latitude, longitude),
        accuracyMeters = accuracy,
        atMillis = elapsedRealtimeNanos / 1_000_000,
        speedMetersPerSecond = if (hasSpeed()) speed else null,
        speedAccuracyMetersPerSecond =
            if (hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null,
    )
