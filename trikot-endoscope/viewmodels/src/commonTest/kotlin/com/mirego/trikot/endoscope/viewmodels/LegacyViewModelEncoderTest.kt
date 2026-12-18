package com.mirego.trikot.endoscope.viewmodels

import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EncoderRegistry
import com.mirego.endoscope.EndoscopeNode
import com.mirego.endoscope.EndoscopeRuntime
import com.mirego.trikot.streams.reactive.ColdPublisher
import com.mirego.trikot.streams.reactive.Publishers
import com.mirego.trikot.viewmodels.mutable.MutableButtonViewModel
import com.mirego.trikot.viewmodels.mutable.MutableInputTextViewModel
import com.mirego.trikot.viewmodels.mutable.MutableLabelViewModel
import com.mirego.trikot.viewmodels.mutable.MutableListItemViewModel
import com.mirego.trikot.viewmodels.mutable.MutableListViewModel
import com.mirego.trikot.viewmodels.mutable.MutablePickerItemViewModel
import com.mirego.trikot.viewmodels.mutable.MutablePickerViewModel
import com.mirego.trikot.viewmodels.mutable.MutableSliderViewModel
import com.mirego.trikot.viewmodels.mutable.MutableToggleSwitchViewModel
import com.mirego.trikot.viewmodels.properties.InputTextEditorAction
import com.mirego.trikot.viewmodels.properties.InputTextType
import com.mirego.trikot.viewmodels.properties.ViewModelAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.reactive.asPublisher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegacyViewModelEncoderTest {
    @Test
    fun aButtonEncodesItsLabelAndTapsThroughItsAction() =
        runTest {
            var taps = 0
            val button =
                MutableButtonViewModel().apply {
                    text = Publishers.just("Se connecter")
                    action = Publishers.just(ViewModelAction { taps++ })
                }
            val harness = Harness(screenOf("primaryButton" to button))

            val encoded = harness.state().obj("primaryButton")
            assertEquals("button", encoded.type())
            assertEquals("Se connecter", encoded.str("text"))
            assertTrue(encoded.bool("enabled"))
            assertFalse(encoded.bool("hidden"))
            assertEquals("Se connecter", harness.action("primaryButton.tap").str("title"))

            harness.perform("primaryButton.tap")
            assertEquals(1, taps)
        }

    @Test
    fun aDisabledButtonAndAButtonWithoutActionIgnoreTheTap() =
        runTest {
            var taps = 0
            val disabled =
                MutableButtonViewModel().apply {
                    text = Publishers.just("Envoyer")
                    enabled = Publishers.just(false)
                    action = Publishers.just(ViewModelAction { taps++ })
                }
            val inert = MutableButtonViewModel().apply { text = Publishers.just("Annuler") }
            val harness = Harness(screenOf("disabled" to disabled, "inert" to inert))

            assertEquals("disabled", harness.perform("disabled.tap").str("reason"))
            assertEquals("noAction", harness.perform("inert.tap").str("reason"))
            assertEquals(0, taps)
            assertFalse(harness.state().obj("disabled").bool("enabled"))
        }

    @Test
    fun aPublisherWithoutSynchronousValueNeverBlocks() =
        runTest {
            val subject = Publishers.publishSubject<String>()
            assertEquals(PublisherSnapshot.Stream, subject.endoscopeCurrentValue())
            assertNull(subject.endoscopeValueOrNull())

            val label = MutableLabelViewModel().apply { text = subject }
            val harness = Harness(screenOf("label" to label))
            val encoded = harness.state().obj("label")
            assertEquals("text", encoded.type())
            assertEquals("stream", encoded.obj("text").type())
        }

    @Test
    fun anInputTextSetsItsValueAndSubmits() =
        runTest {
            var submitted = false
            val field =
                MutableInputTextViewModel().apply {
                    placeholderText = Publishers.just("Courriel")
                    editorAction = Publishers.just(InputTextEditorAction { submitted = true; true })
                }
            val harness = Harness(screenOf("email" to field))

            val encoded = harness.state().obj("email")
            assertEquals("textField", encoded.type())
            assertEquals("Courriel", encoded.str("placeholder"))
            assertTrue(encoded.bool("enabled"))

            harness.perform("email.setText", buildJsonObject { put("text", "jean@example.com") })
            assertEquals("jean@example.com", harness.state().obj("email").str("text"))

            harness.perform("email.submit")
            assertTrue(submitted)
        }

    @Test
    fun aHiddenOrActionlessInputTextRefusesToSubmit() =
        runTest {
            val empty = MutableInputTextViewModel()
            val hidden =
                MutableInputTextViewModel().apply {
                    this.hidden = Publishers.just(true)
                    editorAction = Publishers.just(InputTextEditorAction { true })
                }
            val harness = Harness(screenOf("empty" to empty, "hidden" to hidden))

            assertEquals("noEditorAction", harness.perform("empty.submit").str("reason"))
            assertEquals("hidden", harness.perform("hidden.submit").str("reason"))
        }

    @Test
    fun aToggleFlipsThroughItsSwitchAction() =
        runTest {
            var flips = 0
            val toggle =
                MutableToggleSwitchViewModel().apply {
                    toggleSwitchAction = Publishers.just(ViewModelAction { flips++ })
                }
            val harness = Harness(screenOf("offers" to toggle))

            assertFalse(harness.state().obj("offers").bool("on"))

            harness.perform("offers.setOn", buildJsonObject { put("on", true) })
            assertEquals(1, flips)
            assertEquals("unchanged", harness.perform("offers.setOn", buildJsonObject { put("on", false) }).str("reason"))
            assertEquals(1, flips)
        }

    @Test
    fun aSliderSetsItsValue() =
        runTest {
            val slider = MutableSliderViewModel(minValue = 0, maxValue = 10, initialValue = 3)
            val harness = Harness(screenOf("rating" to slider))

            val encoded = harness.state().obj("rating")
            assertEquals("slider", encoded.type())
            assertEquals(3, encoded.int("value"))

            harness.perform("rating.setValue", buildJsonObject { put("value", 8) })
            assertEquals(8, harness.state().obj("rating").int("value"))
        }

    @Test
    fun aPickerSelectsAnIndexAndListsItsItems() =
        runTest {
            val picker =
                MutablePickerViewModel<String>().apply {
                    elements = Publishers.just(listOf(item("economy", "Économie"), item("business", "Affaires")))
                }
            val disabledPicker =
                MutablePickerViewModel<String>().apply {
                    enabled = Publishers.just(false)
                    elements = Publishers.just(listOf(item("economy", "Économie")))
                }
            val harness = Harness(screenOf("cabin" to picker, "disabledCabin" to disabledPicker))

            val encoded = harness.state().obj("cabin")
            assertEquals("picker", encoded.type())
            assertEquals(0, encoded.int("selectedIndex"))
            assertEquals("Économie", encoded.getValue("items").jsonArray.first().jsonObject.str("displayName"))

            harness.perform("cabin.select", buildJsonObject { put("index", 1) })
            assertEquals(1, harness.state().obj("cabin").int("selectedIndex"))
            assertEquals("disabled", harness.perform("disabledCabin.select", buildJsonObject { put("index", 0) }).str("reason"))
        }

    @Test
    fun listElementsAreKeyedByComparableIdAndKeepTheirActions() =
        runTest {
            var taps = 0
            val first =
                object : MutableListItemViewModel() {
                    init {
                        comparableId = "paris"
                        action = Publishers.just(ViewModelAction { taps++ })
                    }
                }
            val list = MutableListViewModel<MutableListItemViewModel>().apply { elements = Publishers.just(listOf(first)) }
            val harness = Harness(screenOf("trips" to list))

            val elements = harness.state().obj("trips").getValue("elements").jsonArray
            assertEquals("paris", elements.single().jsonObject.str("identifier"))

            harness.perform("trips.elements[paris].tap")
            assertEquals(1, taps)
        }

    @Test
    fun flowSnapshotsReadOnlyPreviouslyAvailableValues() {
        val state = MutableStateFlow(1)
        val publisher = state.asPublisher()
        assertEquals(PublisherSnapshot.Value(1), publisher.endoscopeCurrentValue())
        state.value = 2
        assertEquals(PublisherSnapshot.Value(2), publisher.endoscopeCurrentValue())
        assertEquals(0, state.subscriptionCount.value)
        val shared = MutableSharedFlow<Int>(replay = 2)
        assertEquals(PublisherSnapshot.Stream, shared.asPublisher().endoscopeCurrentValue())
        shared.tryEmit(3)
        shared.tryEmit(4)
        assertEquals(PublisherSnapshot.Value(4), shared.asPublisher().endoscopeCurrentValue())
        assertEquals(0, shared.subscriptionCount.value)
        val cold = flow<Int> { error("must not collect") }
        assertEquals(PublisherSnapshot.Stream, cold.asPublisher().endoscopeCurrentValue())
    }

    @Test
    fun inspectionNeverStartsWork() {
        var starts = 0
        val cold = ColdPublisher { starts++; Publishers.just("unexpected") }
        repeat(1000) { assertEquals(PublisherSnapshot.Stream, cold.endoscopeCurrentValue()) }
        assertEquals(0, starts)
        assertEquals(PublisherSnapshot.Value(null), Publishers.just<String?>(null).endoscopeCurrentValue())
        assertEquals(PublisherSnapshot.Value(3), Publishers.justMany(1, 2, 3).endoscopeCurrentValue())
        assertEquals(PublisherSnapshot.Stream, Publishers.error<Int>(Exception()).endoscopeCurrentValue())
    }

    @Test
    fun passwordIsWritableButNeverEchoed() =
        runTest {
            val field = MutableInputTextViewModel().apply { inputType = Publishers.just(InputTextType.PASSWORD) }
            val harness = Harness(screenOf("field" to field))
            harness.perform("field.setText", buildJsonObject { put("text", "secret") })
            assertEquals("secret", field.userInput.value)
            assertEquals("<redacted>", harness.state().obj("field").str("text"))
        }

    @Test
    fun unknownToggleDoesNotFlipAndLabelsCanTap() =
        runTest {
            var calls = 0
            val toggle = MutableToggleSwitchViewModel().apply {
                checked = Publishers.publishSubject()
                toggleSwitchAction = Publishers.just(ViewModelAction { calls++ })
            }
            val label = MutableLabelViewModel().apply { action = Publishers.just(ViewModelAction { calls++ }) }
            val harness = Harness(screenOf("toggle" to toggle, "label" to label))
            assertEquals("unknownState", harness.perform("toggle.setOn", buildJsonObject { put("on", true) }).str("reason"))
            assertEquals(0, calls)
            harness.perform("label.tap")
            assertEquals(1, calls)
        }

    @Test
    fun invalidSelectionsAreIgnoredAndOrderIsPreserved() =
        runTest {
            val picker = MutablePickerViewModel<String>().apply {
                elements = Publishers.just(listOf(item("z", "Z"), item("a", "A")))
            }
            val slider = MutableSliderViewModel(1, 5, 3)
            val harness = Harness(screenOf("picker" to picker, "slider" to slider))
            for (index in listOf(-1, 2)) {
                assertEquals("indexOutOfBounds", harness.perform("picker.select", buildJsonObject { put("index", index) }).str("reason"))
            }
            assertEquals("outOfRange", harness.perform("slider.setValue", buildJsonObject { put("value", 6) }).str("reason"))
            assertEquals(3, harness.state().obj("slider").int("value"))
            val items = harness.state().obj("picker").getValue("items").jsonArray
            assertEquals(listOf("z", "a"), items.map { it.jsonObject.str("identifier") })
            assertFalse("value" in items.first().jsonObject)
            assertEquals(2, harness.limited(0).obj("picker").obj("items").int("total"))
        }

    @Test
    fun listsRespectVisibilityLimitsAndDuplicateIds() =
        runTest {
            val row = MutableListItemViewModel().apply {
                comparableId = "a]b"
                action = Publishers.just(ViewModelAction { error("unreachable") })
            }
            val list = MutableListViewModel<MutableListItemViewModel>().apply { elements = Publishers.just(listOf(row, row)) }
            val harness = Harness(screenOf("list" to list))
            assertEquals(2, harness.limited(1).obj("list").obj("elements").int("total"))
            assertTrue(harness.names().isEmpty())
            list.elements = Publishers.just(listOf(row))
            assertEquals(listOf("list.elements[a%5Db].tap"), harness.names())
            list.hidden = Publishers.just(true)
            assertTrue(harness.names().isEmpty())
        }

    private fun item(
        id: String,
        displayName: String,
    ): MutablePickerItemViewModel<String> =
        MutablePickerItemViewModel(displayName, id).apply { comparableId = id }

    private fun screenOf(vararg views: Pair<String, Any>): EndoscopeNode {
        val state = views.toMap()
        return object : EndoscopeNode {
            override val name: String = "Screen"

            override fun encodeState(scope: EncodeScope): JsonElement = scope.encode(state)
        }
    }

    private class Harness(node: EndoscopeNode) {
        private val encoders = EncoderRegistry().apply { register(LegacyViewModelEncoder, priority = 100) }
        private val runtime = EndoscopeRuntime({ node }, Dispatchers.Unconfined, encoders = encoders)

        suspend fun state(): JsonObject = call("ls").obj("state")

        suspend fun limited(limit: Int) = call("ls", buildJsonObject { put("maxListItems", limit) }).obj("state")

        suspend fun names() = call("ls").getValue("actions").jsonArray.map { it.jsonObject.str("name") }

        suspend fun action(name: String): JsonObject {
            val actions = call("ls").getValue("actions").jsonArray
            return actions.map { it.jsonObject }
                .firstOrNull { it.str("name") == name }
                ?: error("Action $name is not available: $actions")
        }

        suspend fun perform(
            name: String,
            input: JsonObject? = null,
        ): JsonObject =
            call(
                "do",
                buildJsonObject {
                    put("action", name)
                    input?.let { put("input", it) }
                    put("settle", buildJsonObject { put("quietMs", 0); put("timeoutMs", 0) })
                },
            )

        private suspend fun call(
            method: String,
            params: JsonObject = JsonObject(emptyMap()),
        ): JsonObject {
            val response =
                runtime.handle(
                    buildJsonObject {
                        put("id", "test")
                        put("method", method)
                        put("params", params)
                    },
                )
            assertTrue(response.bool("ok"), "Request failed: $response")
            return response.obj("result")
        }
    }

    private companion object {
        fun JsonObject.type(): String = str("\$c")
        fun JsonObject.obj(key: String): JsonObject = getValue(key).jsonObject
        fun JsonObject.str(key: String): String = getValue(key).jsonPrimitive.content
        fun JsonObject.bool(key: String): Boolean = str(key).toBoolean()
        fun JsonObject.int(key: String): Int = str(key).toInt()
    }
}
