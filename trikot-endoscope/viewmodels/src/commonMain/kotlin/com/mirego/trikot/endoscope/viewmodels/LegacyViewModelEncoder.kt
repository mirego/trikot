package com.mirego.trikot.endoscope.viewmodels

import com.mirego.endoscope.ActionOutcome
import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.Endoscope
import com.mirego.endoscope.EndoscopeAction
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.endoscope.schema.Inputs
import com.mirego.trikot.streams.reactive.NeverPublisher
import com.mirego.trikot.viewmodels.ButtonViewModel
import com.mirego.trikot.viewmodels.ImageViewModel
import com.mirego.trikot.viewmodels.InputTextViewModel
import com.mirego.trikot.viewmodels.LabelViewModel
import com.mirego.trikot.viewmodels.ListViewModel
import com.mirego.trikot.viewmodels.PickerViewModel
import com.mirego.trikot.viewmodels.SliderViewModel
import com.mirego.trikot.viewmodels.ToggleSwitchViewModel
import com.mirego.trikot.viewmodels.ViewModel
import com.mirego.trikot.viewmodels.properties.InputTextEditorAction
import com.mirego.trikot.viewmodels.properties.InputTextType
import com.mirego.trikot.viewmodels.properties.ViewModelAction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.reactivestreams.Publisher

public fun Endoscope.installTrikotViewModels() {
    installation.value
}

private val installation = lazy {
    Endoscope.encoders.register(LegacyViewModelEncoder, priority = LEGACY_ENCODER_PRIORITY)
}

private const val LEGACY_ENCODER_PRIORITY: Int = 100

internal object LegacyViewModelEncoder : EndoscopeEncoder {
    private val textInput = Inputs.text("text")
    private val onInput = Inputs.bool("on")
    private val indexInput = Inputs.int("index")
    private val valueInput = Inputs.int("value")

    override fun canEncode(value: Any): Boolean = value is ViewModel

    override fun encode(
        value: Any,
        scope: EncodeScope,
    ): JsonElement {
        val vm = value as ViewModel
        val enabled = when (vm) {
            is ButtonViewModel -> vm.enabled
            is InputTextViewModel -> vm.enabled
            is ToggleSwitchViewModel -> vm.enabled
            is PickerViewModel<*> -> vm.enabled
            else -> null
        }
        val hidden = vm.hidden.boundOrDefault(false)
        val active = if (enabled == null) true else enabled.boundOrDefault(true)
        val gate = Gate(hidden, active)
        val action = vm.action.endoscopeValueOrNull()
        if (action != null && (action != ViewModelAction.None || vm is ButtonViewModel)) {
            val title = (vm as? LabelViewModel)?.text?.endoscopeValueOrNull()
            scope.addAction(EndoscopeAction("tap", title = title) { gate.run { execute(action) } })
        }
        val state = when (vm) {
            is ButtonViewModel -> component("button") {
                val text = vm.text.json()
                put("content", buildJsonObject { put("text", text) })
                put("text", text)
                put("selected", vm.selected.json())
            }
            is InputTextViewModel -> encodeInput(vm, scope, gate)
            is ToggleSwitchViewModel -> encodeToggle(vm, scope, gate)
            is PickerViewModel<*> -> encodePicker(vm, scope, gate)
            is ListViewModel<*> -> component("list") {
                val rows = vm.elements.endoscopeValueOrNull()
                put(
                    "elements",
                    if (hidden == false) {
                        scope.rows(rows, { it.comparableId }) { row, id ->
                            val state = scope.child("elements[${escape(id)}]").encode(row)
                            if (state is JsonObject) JsonObject(state + ("identifier" to JsonPrimitive(id))) else state
                        }
                    } else {
                        JsonArray(emptyList())
                    }
                )
            }
            is SliderViewModel -> encodeSlider(vm, scope, gate)
            is ImageViewModel -> component("image") {
                put("state", vm.imageState.endoscopeValueOrNull()?.name?.let { JsonPrimitive(it) } ?: stream())
            }
            is LabelViewModel -> component("text") { put("text", vm.text.json()) }
            else -> component("viewModel") {}
        }
        return buildJsonObject {
            for ((key, field) in state) put(key, field)
            put("hidden", hidden?.let { JsonPrimitive(it) } ?: stream())
            if (enabled != null) put("enabled", active?.let { JsonPrimitive(it) } ?: stream())
        }
    }

    private fun encodeInput(vm: InputTextViewModel, scope: EncodeScope, gate: Gate): JsonObject {
        scope.addAction(
            EndoscopeAction("setText", input = textInput) { input ->
                gate.run {
                    vm.setUserInput(textInput.decode(checkNotNull(input)))
                    ActionOutcome.Performed
                }
            }
        )
        scope.addAction(
            EndoscopeAction("submit") {
                gate.run {
                    val action = vm.editorAction.endoscopeValueOrNull()
                    if (action == null || action == InputTextEditorAction.None) {
                        ActionOutcome.Ignored("noEditorAction")
                    } else {
                        action.execute(null)
                        ActionOutcome.Performed
                    }
                }
            }
        )
        return component("textField") {
            val type = vm.inputType.endoscopeValueOrNull()
            put("text", if (type == null || type == InputTextType.PASSWORD) JsonPrimitive("<redacted>") else vm.userInput.json())
            put("placeholder", vm.placeholderText.json())
        }
    }

    private fun encodeToggle(vm: ToggleSwitchViewModel, scope: EncodeScope, gate: Gate): JsonObject {
        val on = vm.checked.endoscopeValueOrNull()
        scope.addAction(
            EndoscopeAction("setOn", input = onInput) { input ->
                gate.run {
                    when (on) {
                        null -> ActionOutcome.Ignored("unknownState")
                        onInput.decode(checkNotNull(input)) -> ActionOutcome.Ignored("unchanged")
                        else -> execute(vm.toggleSwitchAction.endoscopeValueOrNull())
                    }
                }
            }
        )
        return component("toggle") { put("on", on?.let { JsonPrimitive(it) } ?: stream()) }
    }

    private fun encodePicker(vm: PickerViewModel<*>, scope: EncodeScope, gate: Gate): JsonObject {
        val items = vm.elements.endoscopeValueOrNull()
        scope.addAction(
            EndoscopeAction("select", input = indexInput) { input ->
                gate.run {
                    val index = indexInput.decode(checkNotNull(input))
                    when {
                        items == null -> ActionOutcome.Ignored("unknownState")
                        index !in items.indices -> ActionOutcome.Ignored("indexOutOfBounds")
                        else -> {
                            vm.setSelectedElementIndex(index)
                            ActionOutcome.Performed
                        }
                    }
                }
            }
        )
        return component("picker") {
            put("selectedIndex", vm.selectedElementIndex.json())
            put(
                "items",
                scope.rows(items, { it.comparableId }) { item, id ->
                    buildJsonObject {
                        put("identifier", id)
                        put("displayName", item.displayName)
                    }
                }
            )
        }
    }

    private fun encodeSlider(vm: SliderViewModel, scope: EncodeScope, gate: Gate): JsonObject {
        scope.addAction(
            EndoscopeAction("setValue", input = valueInput) { input ->
                gate.run {
                    val value = valueInput.decode(checkNotNull(input))
                    if (value !in vm.minValue..vm.maxValue) {
                        ActionOutcome.Ignored("outOfRange")
                    } else {
                        vm.setSelectedValue(value)
                        ActionOutcome.Performed
                    }
                }
            }
        )
        return component("slider") {
            put("min", vm.minValue)
            put("max", vm.maxValue)
            put("value", vm.selectedValue.json())
        }
    }

    private fun execute(action: ViewModelAction?): ActionOutcome {
        if (action == null || action == ViewModelAction.None) return ActionOutcome.Ignored("noAction")
        action.execute(null)
        return ActionOutcome.Performed
    }

    private class Gate(val hidden: Boolean?, val enabled: Boolean?) {
        fun run(block: () -> ActionOutcome): ActionOutcome = when {
            hidden == true -> ActionOutcome.Ignored("hidden")
            enabled == false -> ActionOutcome.Ignored("disabled")
            hidden == null || enabled == null -> ActionOutcome.Ignored("unknownState")
            else -> block()
        }
    }

    private fun Publisher<Boolean>.boundOrDefault(default: Boolean): Boolean? =
        if (this is NeverPublisher<*>) default else endoscopeValueOrNull()

    private fun Publisher<*>.json(): JsonElement = when (val current = endoscopeValueOrNull()) {
        is String -> JsonPrimitive(current)
        is Boolean -> JsonPrimitive(current)
        is Int -> JsonPrimitive(current)
        else -> stream()
    }

    private fun stream() = component("stream") {}

    private fun escape(id: String) = id.replace("%", "%25").replace("[", "%5B").replace("]", "%5D").replace(".", "%2E")

    private fun <T> EncodeScope.rows(items: List<T>?, identifier: (T) -> String, encode: (T, String) -> JsonElement): JsonElement {
        if (items == null) return stream()
        val visible = items.take(options.maxListItems)
        val counts = visible.groupingBy(identifier).eachCount()
        val result = JsonArray(
            visible.map { item ->
                val id = identifier(item)
                if (id.isBlank() || counts[id] != 1) component("invalidIdentifier") {} else encode(item, id)
            }
        )
        return if (visible.size == items.size) {
            result
        } else {
            buildJsonObject {
                put("\$list", result)
                put("total", items.size)
                put("truncated", true)
            }
        }
    }
}

internal fun component(
    type: String,
    body: JsonObjectBuilder.() -> Unit,
): JsonObject =
    buildJsonObject {
        put("\$c", type)
        body()
    }
