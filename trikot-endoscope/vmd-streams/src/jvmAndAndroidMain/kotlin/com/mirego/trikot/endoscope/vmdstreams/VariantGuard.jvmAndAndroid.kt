package com.mirego.trikot.endoscope.vmdstreams

import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModel

internal actual fun checkStreamsVariantLoaded() {
    val member = VMDViewModel::class.java.declaredMethods.any { it.name == "publisherForPropertyName" }
    check(member) {
        "endoscope-vmd-streams needs the publisher variant of viewmodels-declarative, but the loaded " +
            "VMDViewModel is not it. Depend on viewmodels-declarative (publisher) and on endoscope-vmd-streams " +
            "only, never together with endoscope-vmd-flow."
    }
}
