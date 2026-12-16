package com.mirego.trikot.endoscope.vmd

import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EncoderRegistry
import com.mirego.endoscope.EndoscopeEncoder
import com.mirego.endoscope.EndoscopeNode
import com.mirego.endoscope.EndoscopeRuntime
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDButtonViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDContentPickerItemViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDListViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDLoadingViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDPickerViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDProgressViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDTextFieldViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDToggleViewModelImpl
import com.mirego.trikot.viewmodels.declarative.content.VMDIdentifiableContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextContent
import com.mirego.trikot.viewmodels.declarative.properties.VMDKeyboardType
import com.mirego.trikot.viewmodels.declarative.properties.VMDProgressDetermination
import com.mirego.trikot.viewmodels.declarative.properties.VMDTextContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

abstract class VmdContract {
    private val scope = testScope()

    @AfterTest
    fun tearDown() {
        release(scope)
    }

    @Test
    fun `a button encodes its content and taps through its action block`() =
        runTest {
            var taps = 0
            val button =
                VMDButtonViewModelImpl(scope, VMDTextContent("Se connecter")).apply {
                    setAction { taps++ }
                }
            val harness = Harness(screenOf("primaryButton" to button))

            val encoded = harness.state().obj("primaryButton")
            assertEquals("button", encoded.type())
            assertEquals("Se connecter", encoded.str("text"))
            assertEquals("textContent", encoded.obj("content").type())
            assertTrue(encoded.bool("enabled"))
            assertFalse(encoded.bool("hidden"))

            assertEquals(JsonPrimitive("Se connecter"), harness.action("primaryButton.tap").getValue("title"))
            harness.perform("primaryButton.tap")
            assertEquals(1, taps)
        }

    @Test
    fun `a disabled or hidden button ignores the tap`() =
        runTest {
            var taps = 0
            val disabled =
                VMDButtonViewModelImpl(scope, VMDTextContent("Envoyer")).apply {
                    setAction { taps++ }
                    isEnabled = false
                }
            val hidden =
                VMDButtonViewModelImpl(scope, VMDTextContent("Annuler")).apply {
                    setAction { taps++ }
                    isHidden = true
                }
            val harness = Harness(screenOf("disabled" to disabled, "hidden" to hidden))

            assertEquals("disabled", harness.perform("disabled.tap").str("reason"))
            assertEquals("hidden", harness.perform("hidden.tap").str("reason"))
            assertEquals(0, taps)
        }

    @Test
    fun `a text field sets its text and submits`() =
        runTest {
            var submits = 0
            val field =
                VMDTextFieldViewModelImpl(scope).apply {
                    placeholder = "Courriel"
                    addReturnKeyTapAction { submits++ }
                }
            val harness = Harness(screenOf("email" to field))

            val encoded = harness.state().obj("email")
            assertEquals("textField", encoded.type())
            assertEquals("Courriel", encoded.str("placeholder"))
            assertEquals("Courriel", harness.action("email.setText").str("title"))

            harness.perform("email.setText", buildJsonObject { put("text", "jean@example.com") })
            assertEquals("jean@example.com", field.text)

            harness.perform("email.submit")
            assertEquals(1, submits)
        }

    @Test
    fun `a toggle reports its value and flips through onValueChange`() =
        runTest {
            val toggle = VMDToggleViewModelImpl(scope, VMDTextContent("Recevoir des offres"))
            val harness = Harness(screenOf("offers" to toggle))

            assertFalse(harness.state().obj("offers").bool("on"))

            harness.perform("offers.setOn", buildJsonObject { put("on", true) })
            assertTrue(toggle.isOn)
            assertTrue(harness.state().obj("offers").bool("on"))
        }

    @Test
    fun `a picker lists its items with identifiers and selects an index`() =
        runTest {
            val items =
                listOf(
                    VMDContentPickerItemViewModelImpl(scope, VMDTextContent("Économie"), "economy"),
                    VMDContentPickerItemViewModelImpl(scope, VMDTextContent("Affaires"), "business"),
                )
            val picker = VMDPickerViewModelImpl(scope, items, initialSelectedId = "business")
            val harness = Harness(screenOf("cabin" to picker))

            val encoded = harness.state().obj("cabin")
            assertEquals("picker", encoded.type())
            assertEquals(1, encoded.int("selectedIndex"))
            val encodedItems = encoded.getValue("items").jsonArray
            assertEquals(2, encodedItems.size)
            assertEquals("economy", encodedItems[0].jsonObject.str("identifier"))
            assertEquals("textContent", encodedItems[1].jsonObject.obj("content").type())

            harness.perform("cabin.select", buildJsonObject { put("index", 0) })
            assertEquals(0, picker.selectedIndex)
        }

    @Test
    fun `list elements are keyed by identifier and keep their own actions`() =
        runTest {
            var taps = 0
            val trip = TripViewModel(scope).apply { setAction { taps++ } }
            val list = VMDListViewModelImpl<VMDIdentifiableContent>(scope).apply { elements = listOf(trip) }
            val harness = Harness(screenOf("trips" to list))

            val encoded = harness.state().obj("trips")
            assertEquals("list", encoded.type())
            val elements = encoded.getValue("elements").jsonArray
            assertEquals(1, elements.size)
            assertEquals("button", elements[0].jsonObject.type())

            harness.perform("trips.elements[paris].tap")
            assertEquals(1, taps)
        }

    @Test
    fun `a view model without a component encoder falls back to a property snapshot`() =
        runTest {
            val banner = BannerViewModel(scope)
            val harness = Harness(screenOf("banner" to banner))

            val encoded = harness.state().obj("banner")
            assertEquals("Hors ligne", encoded.str("message"))
            assertFalse(encoded.bool("isHidden"))
            banner.message = "En ligne"
            assertEquals("En ligne", harness.state().obj("banner").str("message"))
        }

    @Test
    fun `a loading indicator reports its state`() =
        runTest {
            val loading = VMDLoadingViewModelImpl(scope).apply { isLoading = true }
            val harness = Harness(screenOf("spinner" to loading))

            val encoded = harness.state().obj("spinner")
            assertEquals("loading", encoded.type())
            assertTrue(encoded.bool("loading"))
        }

    @Test
    fun sensitiveValuesAreMasked() = runTest {
        val field = VMDTextFieldViewModelImpl(scope).apply { keyboardType = VMDKeyboardType.Password }
        val harness = Harness(screenOf("field" to field))
        harness.perform("field.setText", buildJsonObject { put("text", "secret") })
        assertEquals("secret", field.text)
        assertEquals("<redacted>", harness.state().obj("field").str("text"))
        field.keyboardType = VMDKeyboardType.Default
        field.contentType = VMDTextContentType.OneTimeCode
        assertFalse("secret" in harness.state().toString())
    }

    @Test
    fun pickerRejectsUnavailableItems() = runTest {
        val item = VMDContentPickerItemViewModelImpl(scope, VMDTextContent("A"), "a", isEnabled = false)
        val picker = VMDPickerViewModelImpl(scope, listOf(item))
        val initial = picker.selectedIndex
        val empty = VMDPickerViewModelImpl(scope, listOf(item).take(0))
        val emptyHarness = Harness(screenOf("empty" to empty))
        assertEquals("indexOutOfBounds", emptyHarness.perform("empty.select", buildJsonObject { put("index", 0) }).str("reason"))
        val harness = Harness(screenOf("picker" to picker))
        for (index in listOf(-1, 0, 1)) {
            val result = harness.perform("picker.select", buildJsonObject { put("index", index) })
            assertEquals(if (index == 0) "disabled" else "indexOutOfBounds", result.str("reason"))
            assertEquals(initial, picker.selectedIndex)
        }
    }

    @Test
    fun hiddenTruncatedAndDuplicateRowsCannotExposeActions() = runTest {
        val trip = TripViewModel(scope)
        val list = VMDListViewModelImpl<VMDIdentifiableContent>(scope).apply { elements = listOf(trip, trip) }
        val harness = Harness(screenOf("trips" to list))
        assertTrue(harness.actions(50).isEmpty())
        list.elements = listOf(trip)
        assertTrue(harness.actions(0).isEmpty())
        assertEquals(1, harness.actions(50).size)
        list.isHidden = true
        assertTrue(harness.actions(50).isEmpty())
    }

    @Test
    fun handlesNonFiniteProgress() = runTest {
        val progress = VMDProgressViewModelImpl(scope).apply { determination = VMDProgressDetermination(Float.NaN, Float.POSITIVE_INFINITY) }
        val state = Harness(screenOf("bar" to progress)).state().obj("bar")
        assertEquals("unsupported", state.obj("progress").type())
        assertEquals("unsupported", state.obj("total").type())
    }

    @Test
    fun appEncodersCanOverrideGenericSnapshots() = runTest {
        val banner = BannerViewModel(scope)
        val encoder = object : EndoscopeEncoder {
            override fun canEncode(value: Any) = value === banner
            override fun encode(value: Any, scope: EncodeScope): JsonElement = JsonPrimitive("custom")
        }
        val harness = Harness(screenOf("banner" to banner), encoder)
        assertEquals("custom", harness.state().str("banner"))
    }

    @Test
    fun installationSupportsRepeatedCalls() {
        install()
        install()
    }

    private fun screenOf(vararg views: Pair<String, Any>): EndoscopeNode {
        val state = views.toMap()
        return object : EndoscopeNode {
            override val name: String = "Screen"

            override fun encodeState(scope: EncodeScope): JsonElement = scope.encode(state)
        }
    }

    private class Harness(node: EndoscopeNode, custom: EndoscopeEncoder? = null) {
        private val encoders =
            EncoderRegistry().apply {
                register(VmdViewModelEncoder, priority = 100)
                register(VmdContentEncoder, priority = 100)
                if (custom != null) register(custom, priority = 101)
            }
        private val runtime = EndoscopeRuntime({ node }, Dispatchers.Unconfined, encoders = encoders)

        suspend fun state(): JsonObject = call("ls").obj("state")

        suspend fun actions(limit: Int) = call("ls", buildJsonObject { put("maxListItems", limit) }).getValue("actions").jsonArray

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

private class TripViewModel(scope: TestScope) :
    VMDButtonViewModelImpl<VMDTextContent>(scope, VMDTextContent("Paris")),
    VMDIdentifiableContent {
    override val identifier: String = "paris"
}
