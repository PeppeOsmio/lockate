package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import com.peppeosmio.lockate.domain.Battery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Reads this phone's battery, which needs no permission */
class BatteryService(private val context: Context) {
    private val batteryManager = context.getSystemService(BatteryManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    /** Whether the phone's Battery Saver is on, now and at every change */
    fun powerSaveOn(): Flow<Boolean> =
        context
            .systemBroadcasts(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            .map { powerManager.isPowerSaveMode }
            .distinctUntilChanged()

    fun read(): Battery =
        Battery(
            level =
                batteryManager
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    .coerceIn(0, 100),
            // isCharging follows the battery stats, which lag behind the charger being plugged in
            isCharging =
                batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS) ==
                    BatteryManager.BATTERY_STATUS_CHARGING,
        )
}
