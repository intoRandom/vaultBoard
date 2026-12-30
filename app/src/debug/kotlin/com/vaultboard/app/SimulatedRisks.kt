// app/src/debug/kotlin/com/vaultboard/app/SimulatedRisks.kt

package com.vaultboard.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import com.vaultboard.coreids.Risk
import com.vaultboard.coreids.RiskType

@Volatile private var simulated: Set<Risk> = emptySet()

internal fun simulatedRisks(): Set<Risk> = simulated

/**
 * Simulates detections that cannot be triggered on a normal phone. Only through adb (it requires the
 * DUMP permission, which apps don't have); with no risks, it removes them. Forgotten when the process ends:
 *
 * adb shell am start -n com.vaultboard.app/.RiskSimulationActivity --es risks TAMPERING,EMULATOR
 */
class RiskSimulationActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val names = intent.getStringExtra("risks").orEmpty().split(',')
        simulated = RiskType.entries.filter { it.name in names }.mapTo(LinkedHashSet()) { Risk(it) }
        Toast.makeText(this, "Riesgos simulados: $simulated", Toast.LENGTH_LONG).show()
        finish()
    }
}
