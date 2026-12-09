package com.mirego.trikot.endoscope.vmdstreams

import com.mirego.endoscope.Endoscope

public fun Endoscope.installTrikotVmdStreams() {
    checkStreamsVariantLoaded()
    encoders.register(VmdStreamViewModelEncoder, priority = VMD_STREAMS_ENCODER_PRIORITY)
    encoders.register(VmdStreamContentEncoder, priority = VMD_STREAMS_ENCODER_PRIORITY)
}

private const val VMD_STREAMS_ENCODER_PRIORITY: Int = 100
