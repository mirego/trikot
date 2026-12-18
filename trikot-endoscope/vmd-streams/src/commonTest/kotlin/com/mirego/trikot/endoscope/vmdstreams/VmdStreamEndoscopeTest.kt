package com.mirego.trikot.endoscope.vmd

import com.mirego.endoscope.Endoscope
import com.mirego.trikot.endoscope.vmdstreams.installTrikotVmdStreams
import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.VMDPublishedProperty
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.published

internal typealias TestScope = CancellableManager

internal fun testScope(): TestScope = CancellableManager()

internal fun release(scope: TestScope) = scope.cancel()

internal fun install() = Endoscope.installTrikotVmdStreams()

internal class BannerViewModel(cancellableManager: CancellableManager) : VMDViewModelImpl(cancellableManager) {
    private val messageDelegate = published("Hors ligne", this)
    var message: String by messageDelegate

    override val propertyMapping: Map<String, VMDPublishedProperty<*>> by lazy {
        super.propertyMapping.toMutableMap().also { it[this::message.name] = messageDelegate }
    }
}
