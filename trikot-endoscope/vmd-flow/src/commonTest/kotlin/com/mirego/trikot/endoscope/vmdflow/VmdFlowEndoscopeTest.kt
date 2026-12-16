package com.mirego.trikot.endoscope.vmd

import com.mirego.endoscope.Endoscope
import com.mirego.trikot.endoscope.vmdflow.installTrikotVmdFlow
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.VMDFlowProperty
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.emit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel

internal typealias TestScope = CoroutineScope

internal fun testScope(): TestScope = CoroutineScope(Dispatchers.Unconfined + Job())

internal fun release(scope: TestScope) = scope.cancel()

internal fun install() = Endoscope.installTrikotVmdFlow()

internal class BannerViewModel(scope: CoroutineScope) : VMDViewModelImpl(scope) {
    private val messageDelegate = emit("Hors ligne", this, scope)
    var message: String by messageDelegate

    override val propertyMapping: Map<String, VMDFlowProperty<*>> by lazy {
        super.propertyMapping.toMutableMap().also { it[this::message.name] = messageDelegate }
    }
}
