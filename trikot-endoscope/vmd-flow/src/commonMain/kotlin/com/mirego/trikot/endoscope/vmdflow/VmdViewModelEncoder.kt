package com.mirego.trikot.endoscope.vmdflow

import com.mirego.endoscope.ActionOutcome
import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EndoscopeAction
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.endoscope.schema.Inputs
import com.mirego.trikot.viewmodels.declarative.components.VMDButtonViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDHtmlTextViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDImageViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDListViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDLoadingViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDPickerItemViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDPickerViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDProgressViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDTextFieldViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDTextViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDToggleViewModel
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDContentPickerItemViewModelImpl
import com.mirego.trikot.viewmodels.declarative.content.VMDIdentifiableContent
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModel
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

internal object VmdViewModelEncoder : EndoscopeEncoder {
    private val textInput = Inputs.text("text")
    private val onInput = Inputs.bool("on")
    private val indexInput = Inputs.int("index")

    override fun canEncode(value: Any): Boolean = value is VMDViewModel

    override fun encode(
        value: Any,
        scope: EncodeScope,
    ): JsonElement =
        when (value) {
            is VMDButtonViewModel<*> -> encodeButton(value, scope)
            is VMDTextFieldViewModel -> encodeTextField(value, scope)
            is VMDToggleViewModel<*> -> encodeToggle(value, scope)
            is VMDPickerViewModel<*> -> encodePicker(value, scope)
            is VMDListViewModel<*> -> encodeList(value, scope)
            is VMDTextViewModel -> encodeText(value)
            is VMDImageViewModel -> encodeImage(value)
            is VMDLoadingViewModel -> encodeLoading(value)
            is VMDProgressViewModel -> encodeProgress(value)
            is VMDHtmlTextViewModel -> encodeHtmlText(value)
            is VMDPickerItemViewModel -> encodePickerItem(value, scope)
            is VMDViewModelImpl -> scope.encode(value.vmdPropertySnapshot())
            else -> component("unsupported") { put("type", value::class.simpleName ?: "VMDViewModel") }
        }

    private fun encodeButton(
        viewModel: VMDButtonViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        val label = viewModel.content.label()
        scope.addAction(
            EndoscopeAction("tap", title = label) {
                gated(viewModel, viewModel.isEnabled) { viewModel.actionBlock() }
            },
        )
        return component("button") {
            put("content", scope.child("content").encode(viewModel.content))
            label?.let { put("text", it) }
            putCommonState(viewModel, viewModel.isEnabled)
        }
    }

    private fun encodeTextField(
        viewModel: VMDTextFieldViewModel,
        scope: EncodeScope,
    ): JsonElement {
        scope.addAction(
            EndoscopeAction("setText", title = viewModel.placeholder.takeUnless { it.isBlank() }, input = textInput) { input ->
                gated(viewModel, viewModel.isEnabled) {
                    viewModel.onValueChange(textInput.decode(checkNotNull(input)))
                }
            },
        )
        scope.addAction(
            EndoscopeAction("submit") {
                gated(viewModel, viewModel.isEnabled) { viewModel.onReturnKeyTap() }
            },
        )
        return component("textField") {
            put("text", viewModel.text)
            put("placeholder", viewModel.placeholder)
            put("keyboardType", viewModel.keyboardType.name)
            viewModel.contentType?.let { put("contentType", it.name) }
            putCommonState(viewModel, viewModel.isEnabled)
        }
    }

    private fun encodeToggle(
        viewModel: VMDToggleViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        val label = viewModel.label.label()
        scope.addAction(
            EndoscopeAction("setOn", title = label, input = onInput) { input ->
                gated(viewModel, viewModel.isEnabled) {
                    viewModel.onValueChange(onInput.decode(checkNotNull(input)))
                }
            },
        )
        return component("toggle") {
            put("on", viewModel.isOn)
            put("label", scope.child("label").encode(viewModel.label))
            label?.let { put("text", it) }
            putCommonState(viewModel, viewModel.isEnabled)
        }
    }

    private fun encodePicker(
        viewModel: VMDPickerViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        scope.addAction(
            EndoscopeAction("select", input = indexInput) { input ->
                gated(viewModel) {
                    viewModel.selectedIndex = indexInput.decode(checkNotNull(input))
                }
            },
        )
        return component("picker") {
            put("selectedIndex", viewModel.selectedIndex)
            put("items", encodeElements(viewModel.elements, "items", scope))
            putCommonState(viewModel)
        }
    }

    private fun encodeList(
        viewModel: VMDListViewModel<*>,
        scope: EncodeScope,
    ): JsonElement =
        component("list") {
            put("elements", encodeElements(viewModel.elements, "elements", scope))
            putCommonState(viewModel)
        }

    private fun encodeElements(
        elements: List<VMDIdentifiableContent>,
        prefix: String,
        scope: EncodeScope,
    ): JsonElement =
        truncated(
            elements.take(scope.options.maxListItems).map { element ->
                scope.child(elementSegment(prefix, element.identifier)).encode(element)
            },
            elements.size,
        )

    private fun encodePickerItem(
        viewModel: VMDPickerItemViewModel,
        scope: EncodeScope,
    ): JsonElement =
        component("pickerItem") {
            put("identifier", viewModel.identifier)
            (viewModel as? VMDContentPickerItemViewModelImpl<*>)?.let {
                put("content", scope.child("content").encode(it.content))
            }
            putCommonState(viewModel, viewModel.isEnabled)
        }

    private fun encodeText(viewModel: VMDTextViewModel): JsonElement =
        component("text") {
            put("text", viewModel.text)
            if (viewModel.spans.isNotEmpty()) put("spanCount", viewModel.spans.size)
            putCommonState(viewModel)
        }

    private fun encodeImage(viewModel: VMDImageViewModel): JsonElement =
        component("image") {
            putImage(viewModel.image)
            viewModel.contentDescription?.let { put("description", it) }
            putCommonState(viewModel)
        }

    private fun encodeLoading(viewModel: VMDLoadingViewModel): JsonElement =
        component("loading") {
            put("loading", viewModel.isLoading)
            putCommonState(viewModel)
        }

    private fun encodeProgress(viewModel: VMDProgressViewModel): JsonElement =
        component("progress") {
            viewModel.determination?.let { determination ->
                put("progress", determination.progress)
                put("total", determination.total)
            }
            putCommonState(viewModel)
        }

    private fun encodeHtmlText(viewModel: VMDHtmlTextViewModel): JsonElement =
        component("htmlText") {
            put("html", viewModel.html)
            putCommonState(viewModel)
        }

    private fun gated(
        viewModel: VMDViewModel,
        enabled: Boolean = true,
        block: () -> Unit,
    ): ActionOutcome =
        when {
            viewModel.isHidden -> ActionOutcome.Ignored("hidden")
            !enabled -> ActionOutcome.Ignored("disabled")
            else -> {
                block()
                ActionOutcome.Performed
            }
        }
}
