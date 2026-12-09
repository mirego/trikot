package com.mirego.trikot.endoscope.viewmodels

import com.mirego.endoscope.ActionOutcome
import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.Endoscope
import com.mirego.endoscope.EndoscopeAction
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.endoscope.schema.Inputs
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
import com.mirego.trikot.viewmodels.properties.ViewModelAction
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public fun Endoscope.installTrikotViewModels() {
    encoders.register(LegacyViewModelEncoder, priority = LEGACY_ENCODER_PRIORITY)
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
    ): JsonElement =
        when (value) {
            is ButtonViewModel -> encodeButton(value, scope)
            is InputTextViewModel -> encodeInputText(value, scope)
            is ToggleSwitchViewModel -> encodeToggle(value, scope)
            is PickerViewModel<*> -> encodePicker(value, scope)
            is ListViewModel<*> -> encodeList(value, scope)
            is SliderViewModel -> encodeSlider(value, scope)
            is ImageViewModel -> encodeImage(value)
            is LabelViewModel -> encodeLabel(value)
            is ViewModel -> encodeGeneric(value, scope)
            else -> error("Unsupported value: ${value::class.simpleName}")
        }

    private fun encodeButton(
        viewModel: ButtonViewModel,
        scope: EncodeScope,
    ): JsonElement {
        val text = viewModel.text.endoscopeValueOrNull()
        val enabled = viewModel.enabled.endoscopeValueOrNull()
        viewModel.tapAction(viewModel.action.endoscopeValueOrNull(), text, enabled)?.let(scope::addAction)
        return component("button") {
            put("content", buildJsonObject { put("text", text) })
            text?.let { put("text", it) }
            put("enabled", enabled ?: true)
            put("selected", viewModel.selected.endoscopeValueOr(false))
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }
    }

    private fun encodeInputText(
        viewModel: InputTextViewModel,
        scope: EncodeScope,
    ): JsonElement {
        val enabled = viewModel.enabled.endoscopeValueOrNull()
        scope.addAction(
            EndoscopeAction("setText", input = textInput) { input ->
                gated(viewModel, enabled) {
                    viewModel.setUserInput(textInput.decode(checkNotNull(input)))
                }
            },
        )
        scope.addAction(
            EndoscopeAction("submit") {
                val editorAction = viewModel.editorAction.endoscopeValueOrNull()
                gated(viewModel, enabled) {
                    if (editorAction == null || editorAction == InputTextEditorAction.None) {
                        ActionOutcome.Ignored("noEditorAction")
                    } else {
                        editorAction.execute(null)
                        ActionOutcome.Performed
                    }
                }
            },
        )
        return component("textField") {
            put("text", viewModel.userInput.endoscopeValueOr(""))
            put("placeholder", viewModel.placeholderText.endoscopeValueOr(""))
            put("enabled", enabled ?: true)
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }
    }

    private fun encodeToggle(
        viewModel: ToggleSwitchViewModel,
        scope: EncodeScope,
    ): JsonElement {
        val on = viewModel.checked.endoscopeValueOr(false)
        val enabled = viewModel.enabled.endoscopeValueOrNull()
        val action = viewModel.toggleSwitchAction.endoscopeValueOrNull()
        scope.addAction(
            EndoscopeAction("setOn", input = onInput) { input ->
                val requested = onInput.decode(checkNotNull(input))
                gated(viewModel, enabled) {
                    when {
                        requested == on -> ActionOutcome.Ignored("unchanged")
                        action == null || action == ViewModelAction.None -> ActionOutcome.Ignored("noAction")
                        else -> {
                            action.execute(null)
                            ActionOutcome.Performed
                        }
                    }
                }
            },
        )
        return component("toggle") {
            put("on", on)
            put("enabled", enabled ?: true)
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }
    }

    private fun encodePicker(
        viewModel: PickerViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        val enabled = viewModel.enabled.endoscopeValueOrNull()
        val elements = viewModel.elements.endoscopeValueOrNull().orEmpty()
        scope.addAction(
            EndoscopeAction("select", input = indexInput) { input ->
                gated(viewModel, enabled) {
                    viewModel.setSelectedElementIndex(indexInput.decode(checkNotNull(input)))
                }
            },
        )
        return component("picker") {
            put("selectedIndex", viewModel.selectedElementIndex.endoscopeValueOr(-1))
            put("enabled", enabled ?: true)
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
            put(
                "items",
                buildJsonObject {
                    elements.sortedBy { it.comparableId }.forEach { item ->
                        put(
                            item.comparableId,
                            buildJsonObject {
                                put("displayName", item.displayName)
                                put("value", item.value?.toString())
                            },
                        )
                    }
                },
            )
        }
    }

    private fun encodeList(
        viewModel: ListViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        val elements = viewModel.elements.endoscopeValueOrNull().orEmpty()
        val encoded =
            elements.sortedBy { it.comparableId }.map { element ->
                element.comparableId to scope.child("elements[${element.comparableId}]").encode(element)
            }
        return component("list") {
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
            put("elements", buildJsonObject { encoded.forEach { (id, state) -> put(id, state) } })
        }
    }

    private fun encodeSlider(
        viewModel: SliderViewModel,
        scope: EncodeScope,
    ): JsonElement {
        scope.addAction(
            EndoscopeAction("setValue", input = valueInput) { input ->
                gated(viewModel) {
                    viewModel.setSelectedValue(valueInput.decode(checkNotNull(input)))
                }
            },
        )
        return component("slider") {
            put("min", viewModel.minValue)
            put("max", viewModel.maxValue)
            put("value", viewModel.selectedValue.endoscopeValueOr(viewModel.minValue))
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }
    }

    private fun encodeImage(viewModel: ImageViewModel): JsonElement =
        component("image") {
            put("state", viewModel.imageState.endoscopeValueOrNull()?.name)
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }

    private fun encodeLabel(viewModel: LabelViewModel): JsonElement =
        component("text") {
            put("text", viewModel.text.endoscopeValueOr(""))
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }

    private fun encodeGeneric(
        viewModel: ViewModel,
        scope: EncodeScope,
    ): JsonElement {
        viewModel.tapAction(viewModel.action.endoscopeValueOrNull(), null, null)?.let(scope::addAction)
        return component("viewModel") {
            put("hidden", viewModel.hidden.endoscopeValueOr(false))
        }
    }

    private fun ViewModel.tapAction(
        action: ViewModelAction?,
        title: String?,
        enabled: Boolean?,
    ): EndoscopeAction? {
        if (action == null) return null
        return EndoscopeAction("tap", title = title) {
            gated(this, enabled) {
                if (action == ViewModelAction.None) {
                    ActionOutcome.Ignored("noAction")
                } else {
                    action.execute(null)
                    ActionOutcome.Performed
                }
            }
        }
    }

    private fun gated(
        viewModel: ViewModel,
        enabled: Boolean? = null,
        block: () -> Any,
    ): ActionOutcome =
        when {
            viewModel.hidden.endoscopeValueOrNull() == true -> ActionOutcome.Ignored("hidden")
            enabled == false -> ActionOutcome.Ignored("disabled")
            else -> (block() as? ActionOutcome) ?: ActionOutcome.Performed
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
