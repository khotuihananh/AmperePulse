package com.amperepulse.battery

import android.app.Application
import com.amperepulse.battery.data.BatteryMonitorEngine

class AmperePulseApp : Application() {
    val engine: BatteryMonitorEngine by lazy {
        BatteryMonitorEngine(this)
    }
}
