package com.peppeosmio.lockate.platform_service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Emits once it listens, then every time the system broadcasts [action] */
internal fun Context.systemBroadcasts(action: String): Flow<Unit> = callbackFlow {
    val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(Unit)
            }
        }
    ContextCompat.registerReceiver(
        this@systemBroadcasts,
        receiver,
        IntentFilter(action),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    // only now, so whoever reads the state at each signal misses no change
    trySend(Unit)
    awaitClose { unregisterReceiver(receiver) }
}
