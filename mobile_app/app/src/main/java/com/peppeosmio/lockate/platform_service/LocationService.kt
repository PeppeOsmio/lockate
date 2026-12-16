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
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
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

private const val STILL_FIX_WAKE_LOCK_MILLIS = 10_000L

// see docs/architecture/sending.md for why 50 m
private const val FIX_SPACING_METERS = 50f

// the steps the moving request takes, so a speed that changes a little doesn't replace it
private val FIX_INTERVALS_MILLIS = listOf(2, 3, 5, 10, 15, 20, 30, 45, 60).map { it * 1_000L }
private const val MIN_FIX_INTERVAL_MILLIS = 2_000L

// our own position on the map moves smoothly
private const val MAP_FIX_INTERVAL_MILLIS = 2_000L

/**
 * The fastest a send request may get fixes: 90% of its [intervalMillis]. Fused hands every request
 * the fixes of the GPS whoever turns it on, our map or another app, as soon as the request's
 * minimum has passed: by default half the interval, so we would post twice as often. A minimum
 * equal to the interval might instead drop a fix that comes a moment early and wait a whole
 * interval more, past the send loop's 90 s timeout on the 60 s step. Fused doesn't say whether it
 * allows for that, so we leave 10%.
 */
private fun minFixIntervalMillis(intervalMillis: Long) = intervalMillis * 9 / 10

/**
 * The interval that puts the next fix about [FIX_SPACING_METERS] away at [speedMetersPerSecond],
 * rounded down to one of [FIX_INTERVALS_MILLIS]. A fix without speed is taken as indoors, where
 * Fused has only Wi-Fi and we can't be going far.
 */
internal fun fixIntervalMillis(speedMetersPerSecond: Float?): Long {
    if (speedMetersPerSecond == null || speedMetersPerSecond <= 0f)
        return FIX_INTERVALS_MILLIS.last()
    val ideal = FIX_SPACING_METERS / speedMetersPerSecond * 1000
    return FIX_INTERVALS_MILLIS.lastOrNull { it <= ideal } ?: MIN_FIX_INTERVAL_MILLIS
}

/**
 * The step after [currentMillis] for a fix whose speed asks for [idealMillis]: down to it at once,
 * up only one step. Each step lasts longer than the one before, so the interval stays shorter than
 * the time we have been slow, and a stop at a light doesn't leave us blind when it ends.
 */
internal fun nextFixIntervalMillis(currentMillis: Long, idealMillis: Long): Long =
    if (idealMillis <= currentMillis) idealMillis
    else FIX_INTERVALS_MILLIS.first { it > currentMillis }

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

    // The longest interval each collector of getLocationUpdates accepts, null for any. A plain
    // list is enough: only the synchronized onCollectorAdded and onCollectorRemoved change it.
    private val collectorMaxIntervals = mutableListOf<Long?>()
    private var locationCallback: LocationCallback? = null
    private var requestedIntervalMillis = 0L
    private var stepIntervalMillis = MIN_FIX_INTERVAL_MILLIS
    private var isFreshFixRequested = false

    // Fused keeps the CPU on only while it calls us: this lock keeps it on until the send loops
    // take the fix and their own lock for the post. Nothing knows when they did, so it times out.
    private val stillFixWakeLock =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lockate:still-fix")
            .apply { setReferenceCounted(false) }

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
     * The fixes of one shared high-accuracy request, spaced by the speed ([fixIntervalMillis],
     * [nextFixIntervalMillis]): every 2 to 3 s in a car, every 30 s on foot, every 60 s indoors.
     * The request is never longer than the [maxIntervalMillis] of any collector: 30 s in a car.
     */
    @Throws
    fun getLocationUpdates(maxIntervalMillis: Long? = null): Flow<LocationFix> = flow {
        onCollectorAdded(maxIntervalMillis)
        try {
            emitAll(_locationFixes)
        } finally {
            onCollectorRemoved(maxIntervalMillis)
        }
    }

    /**
     * Our position for the map on screen, every 2 s, from a request of its own: the send loops keep
     * the pace of [getLocationUpdates], so looking at the map doesn't make us send faster.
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

    /**
     * A new fix at once to the collectors of [getLocationUpdates], for when the activity changes
     * and the next fix of the request may be a minute away. Its speed sets the interval like any
     * other fix's.
     */
    @Synchronized
    fun requestFreshFix() {
        if (isFreshFixRequested) return
        isFreshFixRequested = true
        val request =
            CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(0)
                .build()
        try {
            fusedLocationClient.getCurrentLocation(request, null).addOnCompleteListener { task ->
                synchronized(this) { isFreshFixRequested = false }
                if (task.isSuccessful) task.result?.let(::onFix)
            }
        } catch (e: SecurityException) {
            isFreshFixRequested = false
        }
    }

    /** The fixes requested by the other collectors and the map, without turning the GPS on */
    fun getPassiveLocationUpdates(): Flow<LocationFix> = _passiveFixes

    /**
     * High-accuracy fixes every [intervalMillis], for when we are still. Fused delivers them in
     * Doze to a location foreground service, so the request is also what wakes the phone; the CPU
     * is then held for [STILL_FIX_WAKE_LOCK_MILLIS] so the fix reaches the send loops before it
     * sleeps again.
     */
    fun getStillLocationUpdates(intervalMillis: Long): Flow<LocationFix> = callbackFlow {
        val request =
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
                .setMinUpdateIntervalMillis(minFixIntervalMillis(intervalMillis))
                .setMaxUpdateDelayMillis(0)
                .build()
        val callback =
            object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { loc ->
                        stillFixWakeLock.acquire(STILL_FIX_WAKE_LOCK_MILLIS)
                        trySend(loc.toFix().copy(speedMetersPerSecond = null))
                    }
                }
            }
        try {
            fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            throw NoPermissionException("")
        }
        awaitClose { fusedLocationClient.removeLocationUpdates(callback) }
    }

    @Synchronized
    private fun onCollectorAdded(maxIntervalMillis: Long?) {
        if (collectorMaxIntervals.isEmpty()) {
            startLocationUpdates()
        }
        collectorMaxIntervals += maxIntervalMillis
        updateRequest()
    }

    @Synchronized
    private fun onCollectorRemoved(maxIntervalMillis: Long?) {
        collectorMaxIntervals.remove(maxIntervalMillis)
        if (collectorMaxIntervals.isEmpty()) {
            stopLocationUpdates()
        } else {
            updateRequest()
        }
    }

    @Synchronized
    private fun onFix(loc: Location) {
        val fix = loc.toFix()
        _locationFixes.tryEmit(fix)
        _passiveFixes.tryEmit(fix)
        // a fresh fix that came after the last collector left
        if (locationCallback == null) return
        stepIntervalMillis =
            nextFixIntervalMillis(stepIntervalMillis, fixIntervalMillis(fix.speedMetersPerSecond))
        updateRequest()
    }

    private fun intervalMillis() =
        collectorMaxIntervals.filterNotNull().fold(stepIntervalMillis, ::minOf)

    @Throws(NoPermissionException::class)
    private fun requestUpdates(intervalMillis: Long) {
        requestedIntervalMillis = intervalMillis
        sendLoopLog.log("gps interval ${intervalMillis / 1000} s")
        try {
            // on the same callback Fused replaces the request
            fusedLocationClient.requestLocationUpdates(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
                    .setMinUpdateIntervalMillis(minFixIntervalMillis(intervalMillis))
                    .build(),
                locationCallback!!,
                Looper.getMainLooper(),
            )
        } catch (e: SecurityException) {
            throw NoPermissionException("")
        }
    }

    private fun updateRequest() {
        val intervalMillis = intervalMillis()
        if (intervalMillis == requestedIntervalMillis) return
        try {
            requestUpdates(intervalMillis)
        } catch (e: NoPermissionException) {
            // the permission was revoked: the old request is dead, and the send loops find out
            // from awaitLocationDisabled
        }
    }

    @Throws(NoPermissionException::class)
    private fun startLocationUpdates() {
        // a new start doesn't know how fast we go: 2 s until the fixes say
        stepIntervalMillis = MIN_FIX_INTERVAL_MILLIS
        locationCallback =
            object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let(::onFix)
                }
            }
        try {
            requestUpdates(MIN_FIX_INTERVAL_MILLIS)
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
        requestedIntervalMillis = 0L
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
        atMillis = time,
        speedMetersPerSecond = if (hasSpeed()) speed else null,
        speedAccuracyMetersPerSecond =
            if (hasSpeedAccuracy()) speedAccuracyMetersPerSecond else null,
    )
