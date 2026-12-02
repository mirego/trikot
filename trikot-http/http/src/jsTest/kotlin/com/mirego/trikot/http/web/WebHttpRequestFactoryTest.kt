package com.mirego.trikot.http.web

import com.mirego.trikot.http.RequestBuilder
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * Tests for [WebHttpRequestFactory] routing between XHR and Fetch implementations.
 *
 * We verify which concrete [com.mirego.trikot.http.HttpRequest] implementation is returned
 * based on [RequestBuilder.useFetchAPI]. No network activity occurs: `request()` only
 * constructs the implementation object; execution is lazy via `execute()`.
 */
class WebHttpRequestFactoryTest {

    private val factory = WebHttpRequestFactory()

    @Test
    fun defaultRequestBuilderUsesXhr() {
        val builder = RequestBuilder()
        // useFetchAPI defaults to false → XHR path
        val request = factory.request(builder)
        assertIs<WebHttpRequest>(request, "Default RequestBuilder (useFetchAPI=false) must produce WebHttpRequest (XHR)")
    }

    @Test
    fun useFetchAPIFalseExplicitlyUsesXhr() {
        val builder = RequestBuilder().apply {
            useFetchAPI = false
        }
        val request = factory.request(builder)
        assertIs<WebHttpRequest>(request, "useFetchAPI=false must produce WebHttpRequest (XHR)")
    }

    @Test
    fun useFetchAPITrueUsesFetch() {
        val builder = RequestBuilder().apply {
            useFetchAPI = true
        }
        val request = factory.request(builder)
        assertIs<WebFetchHttpRequest>(request, "useFetchAPI=true must produce WebFetchHttpRequest (Fetch)")
    }

    @Test
    fun useFetchAPITrueWithKeepAliveUsesFetch() {
        val builder = RequestBuilder().apply {
            useFetchAPI = true
            keepAlive = true
        }
        val request = factory.request(builder)
        assertIs<WebFetchHttpRequest>(request, "useFetchAPI=true with keepAlive=true must produce WebFetchHttpRequest")
    }

    @Test
    fun keepAliveAloneDoesNotSelectFetch() {
        val builder = RequestBuilder().apply {
            // keepAlive without useFetchAPI must NOT switch to Fetch
            keepAlive = true
        }
        val request = factory.request(builder)
        assertIs<WebHttpRequest>(request, "keepAlive=true alone (useFetchAPI=false) must still produce WebHttpRequest (XHR)")
    }
}
