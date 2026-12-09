package com.mirego.trikot.endoscope.vmdflow

import com.mirego.endoscope.Endoscope

public fun Endoscope.installTrikotVmdFlow() {
    encoders.register(VmdViewModelEncoder, priority = VMD_FLOW_ENCODER_PRIORITY)
    encoders.register(VmdContentEncoder, priority = VMD_FLOW_ENCODER_PRIORITY)
}

private const val VMD_FLOW_ENCODER_PRIORITY: Int = 100
