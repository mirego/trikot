package com.mirego.trikot.endoscope.vmdflow

import com.mirego.endoscope.EncodeScope
import com.mirego.endoscope.EncoderRegistry
import com.mirego.endoscope.EndoscopeNode
import com.mirego.endoscope.EndoscopeRuntime
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDButtonViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDContentPickerItemViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDListViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDLoadingViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDPickerViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDTextFieldViewModelImpl
import com.mirego.trikot.viewmodels.declarative.components.impl.VMDToggleViewModelImpl
import com.mirego.trikot.viewmodels.declarative.content.VMDIdentifiableContent
import com.mirego.trikot.viewmodels.declarative.content.VMDTextContent
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.VMDFlowProperty
import com.mirego.trikot.viewmodels.declarative.viewmodel.internal.emit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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

class VmdFlowEndoscopeTest {
    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.Unconfined + job)

    @AfterTest
    fun tearDown() {
        job.cancel()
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
            assertEquals(JsonNull, encoded.getValue("testIdentifier"))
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

    private fun screenOf(vararg views: Pair<String, Any>): EndoscopeNode {
        val state = views.toMap()
        return object : EndoscopeNode {
            override val name: String = "Screen"

            override fun encodeState(scope: EncodeScope): JsonElement = scope.encode(state)
        }
    }

    private class Harness(node: EndoscopeNode) {
        private val encoders =
            EncoderRegistry().apply {
                register(VmdViewModelEncoder, priority = 100)
                register(VmdContentEncoder, priority = 100)
            }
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

private class TripViewModel(scope: CoroutineScope) :
    VMDButtonViewModelImpl<VMDTextContent>(scope, VMDTextContent("Paris")),
    VMDIdentifiableContent {
    override val identifier: String = "paris"
}

private class BannerViewModel(scope: CoroutineScope) : VMDViewModelImpl(scope) {
    private val messageDelegate = emit("Hors ligne", this, scope)
    var message: String by messageDelegate

    override val propertyMapping: Map<String, VMDFlowProperty<*>> by lazy {
        super.propertyMapping.toMutableMap().also { it[this::message.name] = messageDelegate }
    }
}
