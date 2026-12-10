package com.unpainllama.cpanel.demo

import com.unpainllama.cpanel.shared.AlarmIdentity
import com.unpainllama.cpanel.shared.CpanelGateApplication
import com.unpainllama.cpanel.shared.GateCallbacks

class DemoApplication : CpanelGateApplication() {
    override fun createGateCallbacks(): GateCallbacks = object : GateCallbacks {
        override fun declaredAlarmInventory(): Set<AlarmIdentity> = emptySet()
        override suspend fun onTurnedOff() = Unit
        override suspend fun onRestored() = Unit
    }
}
