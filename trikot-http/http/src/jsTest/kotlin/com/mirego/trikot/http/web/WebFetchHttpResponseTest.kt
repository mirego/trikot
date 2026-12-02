package com.mirego.trikot.http.web

import com.mirego.trikot.http.HttpResponse
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Tests for [WebFetchHttpResponse].
 *
 * We build synthetic JS objects in test code to exercise the response-mapping logic without
 * performing any network activity.
 *
 * **Browser API mocking constraint:** `Headers.entries()` requires a real browser `Headers`
 * object; we cannot construct one with arbitrary entries in a pure Kotlin/JS test without
 * access to `new Headers([...])` which is a browser global. We therefore test `parseResponseHeaders`
 * directly with a hand-crafted JS iterator, and verify that an empty-headers response maps
 * to an empty map.
 */
class WebFetchHttpResponseTest {

    // ---------------------------------------------------------------------------
    // Helpers to build synthetic JS objects
    // ---------------------------------------------------------------------------

    /** Build a minimal ArrayBuffer containing [bytes]. */
    private fun makeArrayBuffer(vararg bytes: Byte): ArrayBuffer {
        val buffer = ArrayBuffer(bytes.size)
        val view = Int8Array(buffer)
        for (i in bytes.indices) {
            view.asDynamic()[i] = bytes[i]
        }
        return buffer
    }

    /**
     * Build a fake Fetch `Headers`-like object whose `entries()` method returns a proper
     * ES6 iterator (i.e. an object with a `next()` method yielding `{value, done}`).
     *
     * We cannot use the browser's real `Headers` constructor to inject arbitrary entries,
     * so we hand-craft a minimal JS iterator that satisfies the same protocol.
     */
    private fun makeJsHeadersIterator(entries: List<Pair<String, String>>): dynamic {
        // Build an JS array of [key, value] arrays
        val pairs: dynamic = js("[]")
        entries.forEachIndexed { i, (k, v) ->
            val pair: dynamic = js("[]")
            pair[0] = k
            pair[1] = v
            pairs[i] = pair
        }

        // Build a simple ES6-compatible iterator from the JS array's built-in [Symbol.iterator].
        // Array.prototype[Symbol.iterator] returns a proper ES6 iterator over [key, value] pairs.
        // Then wrap it in a headers-like object with an `entries()` method that returns a fresh iterator.
        val headersObj: dynamic = js("{}")
        headersObj["entries"] = {
            // Use JS Array.prototype.values() / [Symbol.iterator]() — available in all modern browsers
            pairs.values()
        }
        return headersObj
    }

    // ---------------------------------------------------------------------------
    // parseResponseHeaders
    // ---------------------------------------------------------------------------

    @Test
    fun parseResponseHeadersEmptyIterator() {
        val headers = makeJsHeadersIterator(emptyList())
        val result = parseResponseHeaders(headers)
        assertEquals(emptyMap(), result)
    }

    @Test
    fun parseResponseHeadersSingleEntry() {
        val headers = makeJsHeadersIterator(listOf("content-type" to "application/json"))
        val result = parseResponseHeaders(headers)
        assertEquals(mapOf("content-type" to "application/json"), result)
    }

    @Test
    fun parseResponseHeadersMultipleEntries() {
        val headers = makeJsHeadersIterator(
            listOf(
                "content-type" to "application/json",
                "x-request-id" to "abc-123"
            )
        )
        val result = parseResponseHeaders(headers)
        assertEquals(
            mapOf(
                "content-type" to "application/json",
                "x-request-id" to "abc-123"
            ),
            result
        )
    }

    // ---------------------------------------------------------------------------
    // WebFetchHttpResponse
    // ---------------------------------------------------------------------------

    @Test
    fun statusCodeIsExposedCorrectly() {
        val buffer = makeArrayBuffer()
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        assertEquals(200, response.statusCode)
    }

    @Test
    fun nonSuccessStatusCodeIsExposedCorrectly() {
        val buffer = makeArrayBuffer()
        val response = WebFetchHttpResponse(
            jsStatus = 404,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        assertEquals(404, response.statusCode)
        // Callers (HttpRequestPublisher) compare statusCode < 200 || statusCode >= 300
        // to decide whether to throw HttpResponseException. A 404 must round-trip correctly.
    }

    @Test
    fun serverErrorStatusCode() {
        val buffer = makeArrayBuffer()
        val response = WebFetchHttpResponse(
            jsStatus = 503,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        assertEquals(503, response.statusCode)
    }

    @Test
    fun bodyByteArrayMatchesBuffer() {
        val bytes = byteArrayOf(0x48, 0x65, 0x6C, 0x6C, 0x6F) // "Hello"
        val buffer = makeArrayBuffer(*bytes)
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        assertEquals(bytes.toList(), response.bodyByteArray?.toList())
    }

    @Test
    fun nativeBodyStringMatchesUtf8() {
        val text = "Hello"
        val bytes = text.encodeToByteArray()
        val buffer = makeArrayBuffer(*bytes)
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        // nativeBodyString path uses decodeUtf8Body (native TextDecoder when available,
        // Kotlin decodeToString fallback otherwise). Both must produce the same string.
        assertEquals(text, response.nativeBodyString)
    }

    @Test
    fun nullBufferProducesNullBodyByteArray() {
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = null
        )
        assertNull(response.bodyByteArray)
        assertNull(response.nativeBodyString)
    }

    @Test
    fun headersAreParsedFromJsIterator() {
        val buffer = makeArrayBuffer()
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(listOf("content-type" to "text/plain")),
            jsBuffer = buffer
        )
        assertEquals(mapOf("content-type" to "text/plain"), response.headers)
    }

    @Test
    fun sourceIsUnknown() {
        val buffer = makeArrayBuffer()
        val response = WebFetchHttpResponse(
            jsStatus = 200,
            jsHeaders = makeJsHeadersIterator(emptyList()),
            jsBuffer = buffer
        )
        // Matches XHR contract — the browser does not expose network-vs-cache reliably.
        assertEquals(HttpResponse.ResponseSource.UNKNOWN, response.source)
    }
}
