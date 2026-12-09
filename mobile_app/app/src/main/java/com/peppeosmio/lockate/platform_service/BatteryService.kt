package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.os.BatteryManager
import com.peppeosmio.lockate.domain.Battery

/** Reads this phone's battery, which needs no permission */
class BatteryService(context: Context) {
    private val batteryManager = context.getSystemService(BatteryManager::class.java)

    fun read(): Battery =
        Battery(
            level =
                batteryManager
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    .coerceIn(0, 100),
            isCharging = batteryManager.isCharging,
        )
}
