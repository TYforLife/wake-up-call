package app.nodstop.brief

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager

/** What [DeviceGate] needs from the phone right now. The one place both a trip and the Briefing lab read it. */
data class DeviceReadings(
    val batteryPct: Int?,
    val thermalStatus: Int,
    val availMem: Long,
    val totalMem: Long,
    val lowMemory: Boolean,
    /** Plugged in, and Android's power saving (BACKLOG F52): what Now says before Start. */
    val charging: Boolean = false,
    val powerSave: Boolean = false,
) {
    fun verdict(modelBytes: Long, modelLoaded: Boolean): DeviceGate.Verdict =
        DeviceGate.check(batteryPct, thermalStatus, availMem, lowMemory, modelBytes, modelLoaded)

    companion object {
        fun read(ctx: Context): DeviceReadings {
            val mem = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            // Int.MIN_VALUE when the phone doesn't report it.
            val bm = ctx.getSystemService(BatteryManager::class.java)
            val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
            val power = ctx.getSystemService(PowerManager::class.java)
            return DeviceReadings(battery, power.currentThermalStatus, mem.availMem, mem.totalMem, mem.lowMemory, bm.isCharging, power.isPowerSaveMode)
        }
    }
}
