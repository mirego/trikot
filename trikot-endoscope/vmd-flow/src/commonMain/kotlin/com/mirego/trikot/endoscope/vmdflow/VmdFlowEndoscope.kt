package com.mirego.trikot.endoscope.vmdflow

import com.mirego.endoscope.Endoscope
import com.mirego.trikot.endoscope.vmd.VmdContentEncoder
import com.mirego.trikot.endoscope.vmd.VmdViewModelEncoder

public fun Endoscope.installTrikotVmdFlow() {
    installation.value
}

private val installation = lazy {
    Endoscope.encoders.register(VmdViewModelEncoder, priority = VMD_FLOW_ENCODER_PRIORITY)
    Endoscope.encoders.register(VmdContentEncoder, priority = VMD_FLOW_ENCODER_PRIORITY)
}

private const val VMD_FLOW_ENCODER_PRIORITY: Int = 100
