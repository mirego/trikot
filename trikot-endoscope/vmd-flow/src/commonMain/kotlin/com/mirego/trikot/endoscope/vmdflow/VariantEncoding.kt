package com.mirego.trikot.endoscope.vmd

import com.mirego.trikot.viewmodels.declarative.components.VMDHtmlTextViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDTextViewModel
import com.mirego.trikot.viewmodels.declarative.content.VMDTextFlowImagePairContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextPairFlowContent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

internal fun variantState(value: Any): JsonElement? =
    when (value) {
        is VMDHtmlTextViewModel -> component("htmlText") {
            put("html", value.html)
            putCommonState(value)
        }
        is VMDTextPairFlowContent -> component("textPairFlowContent") {
            put("first", streamMarker())
            put("second", streamMarker())
        }
        is VMDTextFlowImagePairContent -> component("textFlowImagePairContent") {
            put("text", streamMarker())
            put("resource", imageResourceName(value.image))
        }
        else -> null
    }

internal fun VMDTextViewModel.spanCount(): Int = spans.size
