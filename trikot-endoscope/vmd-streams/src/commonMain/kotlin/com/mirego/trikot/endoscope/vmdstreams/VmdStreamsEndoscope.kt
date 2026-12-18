package com.mirego.trikot.endoscope.vmdstreams

import com.mirego.endoscope.Endoscope
import com.mirego.trikot.endoscope.vmd.VmdContentEncoder
import com.mirego.trikot.endoscope.vmd.VmdViewModelEncoder

public fun Endoscope.installTrikotVmdStreams() {
    installation.value
}

private val installation = lazy {
    checkStreamsVariantLoaded()
    Endoscope.encoders.register(VmdViewModelEncoder, priority = VMD_STREAMS_ENCODER_PRIORITY)
    Endoscope.encoders.register(VmdContentEncoder, priority = VMD_STREAMS_ENCODER_PRIORITY)
}

private const val VMD_STREAMS_ENCODER_PRIORITY: Int = 100
