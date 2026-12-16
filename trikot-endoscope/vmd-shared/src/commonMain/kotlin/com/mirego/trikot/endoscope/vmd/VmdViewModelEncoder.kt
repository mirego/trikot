package com.mirego.trikot.endoscope.vmd

import com.mirego.endoscope.ActionOutcome
import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EndoscopeAction
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.endoscope.InputSpec
import com.mirego.endoscope.schema.Inputs
import com.mirego.trikot.viewmodels.declarative.components.VMDButtonViewModel
import com.mirego.trikot.viewmodels.declarative.components.VMDControlViewModel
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
import com.mirego.trikot.viewmodels.declarative.properties.VMDKeyboardType
import com.mirego.trikot.viewmodels.declarative.properties.VMDTextContentType
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModel
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
        variantState(value) ?: when (value) {
            is VMDButtonViewModel<*> -> encodeButton(value, scope)
            is VMDTextFieldViewModel -> encodeTextField(value, scope)
            is VMDToggleViewModel<*> -> encodeToggle(value, scope)
            is VMDPickerViewModel<*> -> encodePicker(value, scope)
            is VMDListViewModel<*> -> encodeList(value, scope)
            is VMDTextViewModel -> encodeText(value)
            is VMDImageViewModel -> encodeImage(value)
            is VMDLoadingViewModel -> encodeLoading(value)
            is VMDProgressViewModel -> encodeProgress(value, scope)
            is VMDPickerItemViewModel -> encodePickerItem(value, scope)
            is VMDViewModelImpl -> scope.encode(value.vmdPropertySnapshot())
            else -> component("unsupported") { put("type", value::class.simpleName ?: "VMDViewModel") }
        }

    private fun encodeButton(
        viewModel: VMDButtonViewModel<*>,
        scope: EncodeScope,
    ): JsonElement {
        val label = viewModel.content.label()
        scope.action(viewModel, "tap", label) { viewModel.actionBlock() }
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
        scope.inputAction(viewModel, "setText", textInput, viewModel.placeholder.takeUnless { it.isBlank() }, viewModel::onValueChange)
        scope.action(viewModel, "submit") { viewModel.onReturnKeyTap() }
        return component("textField") {
            val sensitive = viewModel.keyboardType == VMDKeyboardType.Password ||
                viewModel.keyboardType == VMDKeyboardType.NumberPassword ||
                viewModel.contentType == VMDTextContentType.Password ||
                viewModel.contentType == VMDTextContentType.NewPassword ||
                viewModel.contentType == VMDTextContentType.OneTimeCode
            put("text", if (sensitive) "<redacted>" else viewModel.text)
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
        scope.inputAction(viewModel, "setOn", onInput, label, viewModel::onValueChange)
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
                val index = indexInput.decode(checkNotNull(input))
                val item = viewModel.elements.getOrNull(index)
                when {
                    viewModel.isHidden -> ActionOutcome.Ignored("hidden")
                    item == null -> ActionOutcome.Ignored("indexOutOfBounds")
                    else -> gated(item, item.isEnabled) { viewModel.selectedIndex = index }
                }
            },
        )
        return component("picker") {
            put("selectedIndex", viewModel.selectedIndex)
            put("items", encodeElements(viewModel, "items", scope))
            putCommonState(viewModel)
        }
    }

    private fun encodeList(
        viewModel: VMDListViewModel<*>,
        scope: EncodeScope,
    ): JsonElement =
        component("list") {
            put("elements", encodeElements(viewModel, "elements", scope))
            putCommonState(viewModel)
        }

    private fun encodeElements(
        viewModel: VMDListViewModel<*>,
        prefix: String,
        scope: EncodeScope,
    ): JsonElement {
        if (viewModel.isHidden) return JsonArray(emptyList())
        val elements = viewModel.elements
        val visible = elements.take(scope.options.maxListItems)
        val counts = visible.groupingBy { it.identifier }.eachCount()
        val items = visible.map { element ->
            val id = element.identifier
            if (id.isBlank() || counts[id] != 1) {
                component("invalidIdentifier") {}
            } else {
                val state = scope.child(elementSegment(prefix, id)).encode(element)
                if (state is JsonObject) JsonObject(state + ("identifier" to JsonPrimitive(id))) else state
            }
        }
        return truncated(items, elements.size)
    }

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
            viewModel.spanCount().takeIf { it > 0 }?.let { put("spanCount", it) }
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

    private fun encodeProgress(viewModel: VMDProgressViewModel, scope: EncodeScope): JsonElement =
        component("progress") {
            viewModel.determination?.let { determination ->
                put("progress", scope.child("progress").encode(determination.progress))
                put("total", scope.child("total").encode(determination.total))
            }
            putCommonState(viewModel)
        }

    private fun EncodeScope.action(
        vm: VMDControlViewModel,
        name: String,
        title: String? = null,
        perform: () -> Unit,
    ) {
        addAction(EndoscopeAction(name, title = title) { gated(vm, vm.isEnabled, perform) })
    }

    private fun <T> EncodeScope.inputAction(
        vm: VMDControlViewModel,
        name: String,
        spec: InputSpec<T>,
        title: String?,
        perform: (T) -> Unit,
    ) {
        addAction(
            EndoscopeAction(name, title = title, input = spec) { input ->
                gated(vm, vm.isEnabled) { perform(spec.decode(checkNotNull(input))) }
            }
        )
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
