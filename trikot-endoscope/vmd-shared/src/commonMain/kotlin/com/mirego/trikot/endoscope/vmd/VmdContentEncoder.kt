package com.mirego.trikot.endoscope.vmd

import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.trikot.viewmodels.declarative.content.VMDContent
import com.mirego.trikot.viewmodels.declarative.content.VMDIdentifiableContent
import com.mirego.trikot.viewmodels.declarative.content.VMDIdentifiableContentAbstract
import com.mirego.trikot.viewmodels.declarative.content.VMDImageContent
import com.mirego.trikot.viewmodels.declarative.content.VMDImageDescriptorContent
import com.mirego.trikot.viewmodels.declarative.content.VMDNoContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextImagePairContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextPairContent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

internal object VmdContentEncoder : EndoscopeEncoder {
    override fun canEncode(value: Any): Boolean = value is VMDContent

    override fun encode(
        value: Any,
        scope: EncodeScope,
    ): JsonElement =
        variantState(value) ?: when (value) {
            is VMDNoContent -> component("noContent") {}
            is VMDTextContent -> component("textContent") { put("text", value.text) }
            is VMDTextPairContent ->
                component("textPairContent") {
                    put("first", value.first)
                    put("second", value.second)
                }
            is VMDTextImagePairContent ->
                component("textImagePairContent") {
                    put("text", value.text)
                    put("resource", imageResourceName(value.image))
                    value.contentDescription?.let { put("description", it) }
                }
            is VMDImageContent ->
                component("imageContent") {
                    put("resource", imageResourceName(value.image))
                    value.contentDescription?.let { put("description", it) }
                }
            is VMDImageDescriptorContent ->
                component("imageDescriptorContent") {
                    putImage(value.image)
                    value.contentDescription?.let { put("description", it) }
                }
            is VMDIdentifiableContentAbstract<*> ->
                component("identifiableContent") {
                    put("identifier", value.identifier)
                    put("content", scope.child("content").encode(value.content))
                }
            is VMDIdentifiableContent ->
                component("identifiableContent") { put("identifier", value.identifier) }
            else ->
                component("unsupported") {
                    put("type", value::class.simpleName ?: "VMDContent")
                }
        }
}
