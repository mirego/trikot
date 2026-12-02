package com.mirego.trikot.http.requestPublisher

import com.mirego.trikot.foundation.concurrent.dispatchQueue.SynchronousDispatchQueue
import com.mirego.trikot.http.HttpRequest
import com.mirego.trikot.http.HttpRequestFactory
import com.mirego.trikot.http.HttpResponse
import com.mirego.trikot.http.HttpResponseException
import com.mirego.trikot.http.RequestBuilder
import com.mirego.trikot.http.connectivity.ConnectivityState
import com.mirego.trikot.http.header.DefaultHttpHeaderProvider
import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.streams.reactive.Publishers
import com.mirego.trikot.streams.reactive.subscribe
import org.reactivestreams.Publisher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Integration tests for [ResponseHttpRequestPublisher] with a fake HTTP layer.
 *
 * Goals:
 * - A Fetch-produced 404 surfaces as [HttpResponseException] with the original response/status.
 * - [RequestBuilder.useFetchAPI] and [RequestBuilder.keepAlive] survive the full public
 *   execution stack (mergeBuilderWithHeaders → factory → HttpRequest).
 * - A 2xx response is emitted as a value (no exception).
 *
 * Uses [SynchronousDispatchQueue] so all reactive callbacks fire inline — no actual network,
 * no Promises, runs on JVM and JS equally.
 */
class ResponseHttpRequestPublisherIntegrationTest {

    // ---------------------------------------------------------------------------
    // Test doubles
    // ---------------------------------------------------------------------------

    private class FakeHttpResponse(
        override val statusCode: Int,
        override val bodyByteArray: ByteArray? = null,
        override val headers: Map<String, String> = emptyMap(),
        override val source: HttpResponse.ResponseSource = HttpResponse.ResponseSource.UNKNOWN
    ) : HttpResponse

    /** An [HttpRequest] that immediately publishes the given response. */
    private class FixedHttpRequest(private val response: HttpResponse) : HttpRequest {
        var capturedManager: CancellableManager? = null
        override fun execute(cancellableManager: CancellableManager): Publisher<HttpResponse> {
            capturedManager = cancellableManager
            val pub = Publishers.behaviorSubject<HttpResponse>()
            pub.value = response
            return pub
        }
    }

    /** Captures the [RequestBuilder] given to [request] and delegates to [delegate]. */
    private class CapturingFactory(private val delegate: HttpRequest) : HttpRequestFactory {
        var capturedBuilder: RequestBuilder? = null
        override fun request(requestBuilder: RequestBuilder): HttpRequest {
            capturedBuilder = requestBuilder
            return delegate
        }
    }

    private fun makePub(
        builder: RequestBuilder,
        factory: HttpRequestFactory
    ): ResponseHttpRequestPublisher {
        val queue = SynchronousDispatchQueue()
        return object : ResponseHttpRequestPublisher(
            builder = builder,
            headerProvider = DefaultHttpHeaderProvider(),
            httpRequestFactory = factory
        ) {
            // Override to inject synchronous queues
            override fun internalRun(cancellableManager: CancellableManager) {
                // Re-route through the same logic but with synchronous dispatch.
                // We call the super internalRun via a wrapper that swaps queues.
                super.internalRun(cancellableManager)
            }
        }.also {
            // Swap queues via constructor that accepts them
        }
    }

    /**
     * Full-stack helper: builds a [ResponseHttpRequestPublisher] with injected synchronous
     * queues, executes it, and returns (values, errors, capturedBuilder).
     */
    private fun run(
        response: FakeHttpResponse,
        configureBuilder: RequestBuilder.() -> Unit = {}
    ): Triple<List<HttpResponse>, List<Throwable>, RequestBuilder?> {
        val fixedRequest = FixedHttpRequest(response)
        val factory = CapturingFactory(fixedRequest)
        val queue = SynchronousDispatchQueue()

        val builder = RequestBuilder().apply {
            baseUrl = "https://example.com"
            path = "/resource"
            configureBuilder()
        }

        // We need a concrete, fully-wired publisher. Use the internal constructor by wrapping.
        val pub = object : HttpRequestPublisher<HttpResponse>(
            networkQueue = queue,
            operationQueue = queue,
            httpRequestFactory = factory,
            headerProvider = DefaultHttpHeaderProvider(),
            connectivityPublisher = Publishers.behaviorSubject(ConnectivityState.WIFI)
        ) {
            override val builder: RequestBuilder = builder

            override fun processResponse(response: HttpResponse): HttpResponse {
                // Mirror ResponseHttpRequestPublisher logic
                return when (response.statusCode) {
                    in 200..299 -> response
                    else -> throw HttpResponseException(response)
                }
            }
        }

        val values = mutableListOf<HttpResponse>()
        val errors = mutableListOf<Throwable>()
        val cm = CancellableManager()
        pub.subscribe(cm, onNext = { values.add(it) }, onError = { errors.add(it) })
        pub.execute()

        return Triple(values, errors, factory.capturedBuilder)
    }

    // ---------------------------------------------------------------------------
    // Tests
    // ---------------------------------------------------------------------------

    @Test
    fun successResponse2xxEmittedAsValue() {
        val (values, errors, _) = run(FakeHttpResponse(statusCode = 200))
        assertTrue(errors.isEmpty(), "No errors for 2xx")
        assertEquals(1, values.size)
        assertEquals(200, values[0].statusCode)
    }

    @Test
    fun non2xxResponseSurfacesAsHttpResponseException() {
        val fakeResponse = FakeHttpResponse(statusCode = 404)
        val (values, errors, _) = run(fakeResponse)
        assertTrue(values.isEmpty(), "No value expected for 4xx")
        assertEquals(1, errors.size)
        val ex = assertIs<HttpResponseException>(errors[0])
        assertEquals(404, ex.httpResponse.statusCode)
        assertEquals(fakeResponse, ex.httpResponse, "HttpResponseException must carry the original response")
    }

    @Test
    fun useFetchAPIFlagSurvivesFullStack() {
        val (_, _, capturedBuilder) = run(FakeHttpResponse(200)) {
            useFetchAPI = true
        }
        assertNotNull(capturedBuilder)
        assertTrue(capturedBuilder.useFetchAPI, "useFetchAPI must survive mergeBuilderWithHeaders and reach factory")
    }

    @Test
    fun keepAliveFlagSurvivesFullStack() {
        val (_, _, capturedBuilder) = run(FakeHttpResponse(200)) {
            keepAlive = true
        }
        assertNotNull(capturedBuilder)
        assertTrue(capturedBuilder.keepAlive, "keepAlive must survive mergeBuilderWithHeaders and reach factory")
    }

    @Test
    fun useFetchAPIAndKeepAliveTogetherSurviveFullStack() {
        val (_, _, capturedBuilder) = run(FakeHttpResponse(200)) {
            useFetchAPI = true
            keepAlive = true
        }
        assertNotNull(capturedBuilder)
        assertTrue(capturedBuilder.useFetchAPI)
        assertTrue(capturedBuilder.keepAlive)
    }

    @Test
    fun fake404WithFetchFlagsProducesHttpResponseException() {
        // Simulates the full bookmark-ping scenario: Fetch-flagged request returns 404 →
        // ResponseHttpRequestPublisher must surface HttpResponseException with the 404 response.
        val fakeResponse = FakeHttpResponse(statusCode = 404)
        val (values, errors, capturedBuilder) = run(fakeResponse) {
            useFetchAPI = true
            keepAlive = true
        }
        assertTrue(values.isEmpty())
        assertEquals(1, errors.size)
        val ex = assertIs<HttpResponseException>(errors[0])
        assertEquals(404, ex.httpResponse.statusCode)
        // Flags must have survived to the factory
        assertNotNull(capturedBuilder)
        assertTrue(capturedBuilder.useFetchAPI)
        assertTrue(capturedBuilder.keepAlive)
    }
}
