package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

class ConnectivityService(private val context: Context) {
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    fun isNetworkAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun networkAvailability(): Flow<Boolean> = callbackFlow {
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(true)
                }

                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
        val request =
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
        connectivityManager.registerNetworkCallback(request, callback)
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }

    suspend fun awaitNetworkAvailable() {
        if (isNetworkAvailable()) return
        networkAvailability().first { it }
    }

    /** The network we can use now, or null: also while Doze keeps us off it */
    private fun usableNetwork(): Flow<Network?> = callbackFlow {
        trySend(connectivityManager.activeNetwork.takeIf { isNetworkAvailable() })
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                private var isValidated = false
                // null until Android says it, which it does after the capabilities
                private var isBlocked: Boolean? = null

                private fun update(network: Network) {
                    val isBlocked = isBlocked ?: return
                    trySend(network.takeIf { isValidated && !isBlocked })
                }

                override fun onAvailable(network: Network) {
                    isValidated = false
                    isBlocked = null
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    update(network)
                }

                override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                    isBlocked = blocked
                    update(network)
                }

                override fun onLost(network: Network) {
                    isValidated = false
                    trySend(null)
                }
            }
        connectivityManager.registerDefaultNetworkCallback(callback)
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }

    /** Suspends until the network comes back, or changes to another one */
    suspend fun awaitNetworkReturn() {
        usableNetwork().distinctUntilChanged().drop(1).first { it != null }
    }
}
