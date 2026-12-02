package com.mirego.trikot.http.requestPublisher

import com.mirego.trikot.foundation.concurrent.dispatchQueue.SynchronousDispatchQueue
import com.mirego.trikot.http.CachePolicy
import com.mirego.trikot.http.HttpMethod
import com.mirego.trikot.http.HttpRequest
import com.mirego.trikot.http.HttpRequestFactory
import com.mirego.trikot.http.HttpResponse
import com.mirego.trikot.http.RequestBuilder
import com.mirego.trikot.http.header.DefaultHttpHeaderProvider
import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.streams.reactive.Publishers
import org.reactivestreams.Publisher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Regression tests: [HttpRequestPublisher.mergeBuilderWithHeaders] must preserve
 * [RequestBuilder.useFetchAPI] and [RequestBuilder.keepAlive] after header merging.
 *
 * Also verifies that when [RequestBuilder.useFetchAPI] is true the factory receives a builder
 * with that flag set, so the correct [HttpRequest] implementation would be selected.
 */
class HttpRequestPublisherFlagsTest {

    // ---------------------------------------------------------------------------
    // Test doubles
    // ---------------------------------------------------------------------------

    /** Captures the [RequestBuilder] passed to [request] for assertion. */
    private class CapturingHttpRequestFactory : HttpRequestFactory {
        var capturedBuilder: RequestBuilder? = null

        override fun request(requestBuilder: RequestBuilder): HttpRequest {
            capturedBuilder = requestBuilder
            return NoOpHttpRequest()
        }
    }

    /** An [HttpRequest] that immediately publishes a minimal 200 OK response. */
    private class NoOpHttpRequest : HttpRequest {
        override fun execute(cancellableManager: CancellableManager): Publisher<HttpResponse> {
            val publisher = Publishers.behaviorSubject<HttpResponse>()
            publisher.value = MinimalHttpResponse()
            return publisher
        }
    }

    /** Minimal in-memory [HttpResponse] with status 200 and empty body/headers. */
    private class MinimalHttpResponse : HttpResponse {
        override val statusCode = 200
        override val bodyByteArray: ByteArray? = null
        override val headers: Map<String, String> = emptyMap()
        override val source = HttpResponse.ResponseSource.UNKNOWN
    }

    /** Concrete [HttpRequestPublisher] with an injected [RequestBuilder]. */
    private class TestHttpRequestPublisher(
        override val builder: RequestBuilder,
        factory: HttpRequestFactory,
        queue: SynchronousDispatchQueue
    ) : HttpRequestPublisher<HttpResponse>(
        networkQueue = queue,
        operationQueue = queue,
        httpRequestFactory = factory,
        headerProvider = DefaultHttpHeaderProvider(),
        connectivityPublisher = Publishers.behaviorSubject(
            com.mirego.trikot.http.connectivity.ConnectivityState.WIFI
        )
    ) {
        override fun processResponse(response: HttpResponse): HttpResponse = response
    }

    // ---------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------

    private fun buildPublisher(
        factory: CapturingHttpRequestFactory,
        configure: RequestBuilder.() -> Unit
    ): TestHttpRequestPublisher {
        val queue = SynchronousDispatchQueue()
        val builder = RequestBuilder().apply {
            baseUrl = "https://example.com"
            path = "/ping"
            configure()
        }
        return TestHttpRequestPublisher(builder, factory, queue)
    }

    private fun runAndCapture(configure: RequestBuilder.() -> Unit): RequestBuilder {
        val factory = CapturingHttpRequestFactory()
        val pub = buildPublisher(factory, configure)
        pub.execute()
        return assertNotNull(factory.capturedBuilder, "Factory must have captured a RequestBuilder")
    }

    // ---------------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------------

    @Test
    fun useFetchAPIFalsePreservedAfterHeaderMerge() {
        val captured = runAndCapture { useFetchAPI = false }
        assertTrue(!captured.useFetchAPI, "useFetchAPI=false must survive mergeBuilderWithHeaders")
    }

    @Test
    fun useFetchAPITruePreservedAfterHeaderMerge() {
        val captured = runAndCapture { useFetchAPI = true }
        assertTrue(captured.useFetchAPI, "useFetchAPI=true must survive mergeBuilderWithHeaders")
    }

    @Test
    fun keepAliveFalsePreservedAfterHeaderMerge() {
        val captured = runAndCapture { keepAlive = false }
        assertTrue(!captured.keepAlive, "keepAlive=false must survive mergeBuilderWithHeaders")
    }

    @Test
    fun keepAliveTruePreservedAfterHeaderMerge() {
        val captured = runAndCapture { keepAlive = true }
        assertTrue(captured.keepAlive, "keepAlive=true must survive mergeBuilderWithHeaders")
    }

    @Test
    fun useFetchAPIAndKeepAliveBothTruePreserved() {
        val captured = runAndCapture {
            useFetchAPI = true
            keepAlive = true
        }
        assertTrue(captured.useFetchAPI, "useFetchAPI must survive mergeBuilderWithHeaders")
        assertTrue(captured.keepAlive, "keepAlive must survive mergeBuilderWithHeaders")
    }

    @Test
    fun headersAreMergedWhileFlagsArePreserved() {
        val factory = CapturingHttpRequestFactory()
        val pub = buildPublisher(factory) {
            useFetchAPI = true
            keepAlive = true
            headers = mapOf("X-Custom" to "custom-value")
            method = HttpMethod.POST
        }
        pub.execute()
        val captured = assertNotNull(factory.capturedBuilder)

        // Flags preserved
        assertTrue(captured.useFetchAPI)
        assertTrue(captured.keepAlive)
        // Request headers must include the original custom header
        assertTrue(
            captured.headers.containsKey("X-Custom"),
            "Custom header must survive header merge (got: ${captured.headers})"
        )
        // Method and other fields preserved
        assertEquals(HttpMethod.POST, captured.method)
    }

    @Test
    fun existingFieldsAreUnchangedByFlagAddition() {
        val captured = runAndCapture {
            useFetchAPI = true
            keepAlive = true
            method = HttpMethod.POST
            timeout = 42
            cachePolicy = CachePolicy.RELOAD_IGNORING_CACHE_DATA
        }
        assertEquals(HttpMethod.POST, captured.method)
        assertEquals(42, captured.timeout)
        assertEquals(CachePolicy.RELOAD_IGNORING_CACHE_DATA, captured.cachePolicy)
        assertTrue(captured.useFetchAPI)
        assertTrue(captured.keepAlive)
    }
}
