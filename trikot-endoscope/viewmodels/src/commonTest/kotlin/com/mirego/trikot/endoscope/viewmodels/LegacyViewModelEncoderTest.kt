package com.mirego.trikot.endoscope.viewmodels

import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EncoderRegistry
import com.mirego.endoscope.EndoscopeNode
import com.mirego.endoscope.EndoscopeRuntime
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
import com.mirego.trikot.viewmodels.properties.ViewModelAction
import kotlinx.coroutines.Dispatchers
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
            assertEquals("", encoded.str("text"))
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
            assertEquals("Économie", encoded.obj("items").obj("economy").str("displayName"))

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

            val elements = harness.state().obj("trips").obj("elements")
            assertTrue("paris" in elements.keys, "$elements")

            harness.perform("trips.elements[paris].tap")
            assertEquals(1, taps)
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
