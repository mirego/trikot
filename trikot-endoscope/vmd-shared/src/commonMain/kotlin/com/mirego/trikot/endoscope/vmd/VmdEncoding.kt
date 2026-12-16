package com.mirego.trikot.endoscope.vmd

import com.mirego.trikot.viewmodels.declarative.content.VMDContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextImagePairContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextPairContent
import com.mirego.trikot.viewmodels.declarative.properties.VMDImageDescriptor
import com.mirego.trikot.viewmodels.declarative.properties.VMDImageResource
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun component(
    type: String,
    body: JsonObjectBuilder.() -> Unit,
): JsonObject =
    buildJsonObject {
        put("\$c", type)
        body()
    }

internal fun JsonObjectBuilder.putCommonState(
    viewModel: VMDViewModel,
    enabled: Boolean? = null,
) {
    enabled?.let { put("enabled", it) }
    put("hidden", viewModel.isHidden)
}

internal fun VMDContent?.label(): String? =
    when (this) {
        is VMDTextContent -> text
        is VMDTextImagePairContent -> text
        is VMDTextPairContent -> first.ifBlank { second }
        else -> null
    }.takeUnless { it.isNullOrBlank() }

internal fun imageResourceName(resource: VMDImageResource): String =
    (resource as? Enum<*>)?.name ?: resource::class.simpleName ?: "Unknown"

internal fun JsonObjectBuilder.putImage(image: VMDImageDescriptor) {
    when (image) {
        is VMDImageDescriptor.Local -> put("resource", imageResourceName(image.imageResource))
        is VMDImageDescriptor.Remote -> {
            image.url?.let { put("url", it.substringBefore('?').substringBefore('#')) }
            put("placeholderResource", imageResourceName(image.placeholderImageResource))
        }
    }
}

internal fun truncated(
    items: List<JsonElement>,
    total: Int,
): JsonElement =
    if (items.size == total) {
        JsonArray(items)
    } else {
        buildJsonObject {
            put("\$list", JsonArray(items))
            put("total", total)
            put("truncated", true)
        }
    }

internal fun streamMarker(): JsonObject = component("stream") {}

internal fun elementSegment(
    prefix: String,
    identifier: String,
): String {
    val escaped = identifier.replace("%", "%25").replace("[", "%5B").replace("]", "%5D").replace(".", "%2E")
    return "$prefix[$escaped]"
}
