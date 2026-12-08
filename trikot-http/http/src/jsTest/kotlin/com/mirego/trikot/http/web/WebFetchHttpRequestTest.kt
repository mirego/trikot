package com.mirego.trikot.http.web

import com.mirego.trikot.http.HttpMethod
import com.mirego.trikot.http.HttpResponse
import com.mirego.trikot.http.RequestBuilder
import com.mirego.trikot.http.exception.HttpFetchKeepAliveNotAvailableException
import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.streams.reactive.subscribe
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Execution-level tests for [WebFetchHttpRequest].
 *
 * ## Async determinism
 *
 * `kotlin-test-js` running under Karma supports `@Test` functions that return `Promise<Unit>`:
 * the test framework awaits the promise before marking the test as passed/failed.
 *
 * To avoid guessing microtask-tick counts, we use a **[Deferred]** helper (a thin wrapper
 * around the native `Promise` constructor that exposes `resolve`/`reject` callbacks). We
 * subscribe to the [com.mirego.trikot.streams.reactive.BehaviorSubject] publisher with
 * `onNext`/`onError` callbacks that call `deferred.resolve()` on first emission. The test body
 * is the deferred promise — it only proceeds once the publisher has emitted, so assertions are
 * made on settled data with zero guessing.
 *
 * ## Injected seams
 *
 * [WebFetchHttpRequest] exposes three injectable factories at construction time:
 * - `fetchFn`                — replaces browser `fetch`; we capture the `RequestInit`.
 * - `abortControllerFactory` — replaces `new AbortController()`; we supply a fake controller.
 * - `timerScheduler` / `timerCanceller` — replace `setTimeout`/`clearTimeout`; we capture
 *   the callback and fire it on demand, and count cancellation calls.
 */
class WebFetchHttpRequestTest {

    // ---------------------------------------------------------------------------
    // Deferred — deterministic async helper
    // ---------------------------------------------------------------------------

    /**
     * A minimal controlled Promise: exposes [resolve] and [reject] so a subscriber callback
     * can settle the promise when the publisher emits, rather than guessing microtask counts.
     */
    private class Deferred<T> {
        private var resolveRef: ((T) -> Unit)? = null
        private var rejectRef: ((Throwable) -> Unit)? = null

        val promise: Promise<T> = Promise { res, rej ->
            resolveRef = res
            rejectRef = rej
        }

        fun resolve(value: T) { resolveRef?.invoke(value) }
        fun reject(cause: Throwable) { rejectRef?.invoke(cause) }
    }

    // ---------------------------------------------------------------------------
    // Fake AbortController
    // ---------------------------------------------------------------------------

    /**
     * A fake AbortController backed by a plain JS object.
     * Tracks abort() call count and exposes the signal object placed in RequestInit.
     */
    private class FakeAbortController {
        val signal: dynamic = js("{}")
        var abortCount = 0

        init {
            signal["aborted"] = false
        }

        fun abort() {
            abortCount++
            signal["aborted"] = true
        }

        fun factory(): dynamic {
            val self = this
            val ctrl: dynamic = js("{}")
            ctrl["signal"] = signal
            ctrl["abort"] = { self.abort() }
            return ctrl
        }
    }

    // ---------------------------------------------------------------------------
    // Fake timer
    // ---------------------------------------------------------------------------

    /**
     * A fake timer scheduler. Captures the scheduled callback and delay; does NOT fire
     * automatically. Call [fire] to invoke the timeout callback manually in tests.
     */
    private class FakeTimer {
        var scheduledCallback: (() -> Unit)? = null
        var scheduledDelayMs: Int = -1
        var cancelCount = 0
        private var nextId = 1

        val scheduler: TimerScheduler = { delayMs, callback ->
            scheduledDelayMs = delayMs
            scheduledCallback = callback
            val id: dynamic = nextId++
            id
        }

        val canceller: TimerCanceller = { _ ->
            cancelCount++
        }

        fun fire() { scheduledCallback?.invoke() }
    }

    // ---------------------------------------------------------------------------
    // Fake fetch infrastructure
    // ---------------------------------------------------------------------------

    private data class FetchCapture(val url: String, val init: dynamic)

    private fun makeJsArrayBuffer(vararg bytes: Byte): dynamic {
        val ab = js("new ArrayBuffer(bytes.length)")
        val view = js("new Int8Array(ab)")
        for (i in bytes.indices) { view[i] = bytes[i] }
        return ab
    }

    private fun makeFakeResponse(
        status: Int,
        buffer: dynamic,
        headerEntries: List<Pair<String, String>> = emptyList(),
        arrayBufferFn: (() -> Promise<dynamic>)? = null
    ): dynamic {
        val pairs: dynamic = js("[]")
        headerEntries.forEachIndexed { i, (k, v) ->
            val pair: dynamic = js("[]")
            pair[0] = k; pair[1] = v
            pairs[i] = pair
        }
        val r: dynamic = js("{}")
        r["status"] = status
        r["arrayBuffer"] = arrayBufferFn ?: { Promise.resolve<dynamic>(buffer) }
        r["headers"] = js("{}")
        r["headers"]["entries"] = { pairs.values() }
        return r
    }

    private fun defaultBuilder() = RequestBuilder().apply {
        baseUrl = "https://example.com"
        path = "/"
    }

    /**
     * Build a [WebFetchHttpRequest] with given seams.
     * Returns (request, captureList).
     */
    private fun makeRequest(
        builder: RequestBuilder = defaultBuilder(),
        fetchPromise: Promise<dynamic>,
        fakeController: FakeAbortController = FakeAbortController(),
        fakeTimer: FakeTimer = FakeTimer(),
        keepAliveSupportChecker: KeepAliveSupportChecker = { true }
    ): Pair<WebFetchHttpRequest, MutableList<FetchCapture>> {
        val captures = mutableListOf<FetchCapture>()
        val request = WebFetchHttpRequest(
            requestBuilder = builder,
            fetchFn = { url, init ->
                captures.add(FetchCapture(url, init))
                fetchPromise
            },
            abortControllerFactory = { fakeController.factory() },
            timerScheduler = fakeTimer.scheduler,
            timerCanceller = fakeTimer.canceller,
            keepAliveSupportChecker = keepAliveSupportChecker
        )
        return request to captures
    }

    /**
     * Execute [request] and return a [Promise<Unit>] that resolves once the publisher emits
     * its first value or error. Assertions are made inside [block] with settled data.
     */
    private fun runAndAwait(
        request: WebFetchHttpRequest,
        cm: CancellableManager = CancellableManager(),
        block: (values: List<HttpResponse>, errors: List<Throwable>) -> Unit
    ): Promise<Unit> {
        val values = mutableListOf<HttpResponse>()
        val errors = mutableListOf<Throwable>()
        val deferred = Deferred<Unit>()

        request.execute(cm).subscribe(
            cm,
            onNext = {
                values.add(it)
                deferred.resolve(Unit)
            },
            onError = {
                errors.add(it)
                deferred.resolve(Unit) // resolve the deferred so the test can assert on errors
            }
        )

        return deferred.promise.then<Unit>({ _ ->
            block(values, errors)
        }, null)
    }

    // ---------------------------------------------------------------------------
    // RequestInit inspection (URL, method, headers, keepalive, signal, body)
    // These are still synchronous captures — the deferred fires after full settlement.
    // ---------------------------------------------------------------------------

    @Test
    fun fetchReceivesCorrectUrlAndMethod(): Promise<Unit> {
        val builder = RequestBuilder().apply {
            baseUrl = "https://example.com"
            path = "/ping"
            method = HttpMethod.POST
        }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            val cap = captures.first()
            assertEquals("https://example.com/ping", cap.url)
            assertEquals("POST", cap.init["method"].unsafeCast<String>())
        }
    }

    @Test
    fun fetchReceivesRequestHeaders(): Promise<Unit> {
        val builder = RequestBuilder().apply {
            baseUrl = "https://example.com"
            path = "/api"
            headers = mapOf("Authorization" to "Bearer token", "X-Custom" to "value")
        }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            assertEquals("Bearer token", captures.first().init["headers"]["Authorization"].unsafeCast<String>())
            assertEquals("value", captures.first().init["headers"]["X-Custom"].unsafeCast<String>())
        }
    }

    @Test
    fun keepaliveFalseForwardedWhenFalse(): Promise<Unit> {
        val builder = defaultBuilder().apply { keepAlive = false }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            assertEquals(false, captures.first().init["keepalive"].unsafeCast<Boolean>())
        }
    }

    @Test
    fun keepaliveTrueForwardedWhenTrue(): Promise<Unit> {
        val builder = defaultBuilder().apply { keepAlive = true }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            assertEquals(true, captures.first().init["keepalive"].unsafeCast<Boolean>())
        }
    }

    @Test
    fun keepaliveUnsupportedFailsBeforeFetchIsInvoked(): Promise<Unit> {
        val builder = defaultBuilder().apply { keepAlive = true }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer())),
            keepAliveSupportChecker = { false }
        )
        return runAndAwait(req) { values, errors ->
            assertTrue(values.isEmpty())
            assertTrue(captures.isEmpty(), "fetch must not be invoked when keepalive is known to be unsupported")
            assertIs<HttpFetchKeepAliveNotAvailableException>(errors.firstOrNull())
        }
    }

    @Test
    fun keepaliveTypeErrorRejectionIsMappedToKeepaliveUnavailable(): Promise<Unit> {
        val keepAliveError: dynamic = js("new TypeError('Failed to execute fetch: keepalive is not supported')")
        val rejection: Promise<dynamic> = Promise { _, reject ->
            reject(keepAliveError.unsafeCast<Throwable>())
        }
        val builder = defaultBuilder().apply { keepAlive = true }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = rejection
        )

        return runAndAwait(req) { values, errors ->
            assertTrue(values.isEmpty())
            assertEquals(1, captures.size)
            assertIs<HttpFetchKeepAliveNotAvailableException>(errors.firstOrNull())
        }
    }

    @Test
    fun genericTypeErrorRejectionIsNotMappedToKeepaliveUnavailable(): Promise<Unit> {
        val genericError: dynamic = js("new TypeError('Failed to fetch')")
        val rejection: Promise<dynamic> = Promise { _, reject ->
            reject(genericError.unsafeCast<Throwable>())
        }
        val builder = defaultBuilder().apply { keepAlive = true }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = rejection
        )

        return runAndAwait(req) { values, errors ->
            assertTrue(values.isEmpty())
            assertEquals(1, captures.size)
            val error = errors.firstOrNull()
            assertIs<JsFetchError>(error)
            assertEquals("TypeError", error.jsName)
            assertEquals("Failed to fetch", error.jsMessage)
        }
    }

    @Test
    fun signalIsTheSameObjectAsControllerSignal(): Promise<Unit> {
        val fakeController = FakeAbortController()
        // Plant a unique marker on the signal so we can verify identity without JS ===.
        val marker = "trikot-test-marker-${fakeController.hashCode()}"
        fakeController.signal["_testMarker"] = marker

        val (req, captures) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer())),
            fakeController = fakeController
        )
        return runAndAwait(req) { _, _ ->
            // The signal in RequestInit must carry the marker we planted on the controller's signal.
            val initSignal = captures.first().init["signal"]
            assertNotNull(initSignal, "RequestInit must contain a signal")
            val markerFromInit: String? = try {
                initSignal["_testMarker"].unsafeCast<String>()
            } catch (@Suppress("SwallowedException") e: Throwable) {
                null
            }
            assertEquals(marker, markerFromInit, "RequestInit.signal must be the AbortController's own signal (marker mismatch)")
        }
    }

    @Test
    fun bodyOmittedForGet(): Promise<Unit> {
        val builder = defaultBuilder().apply { method = HttpMethod.GET; body = "dropped" }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            val body = captures.first().init["body"]
            assertTrue(body == null || body == undefined, "body must be omitted for GET")
        }
    }

    @Test
    fun bodyOmittedForHead(): Promise<Unit> {
        val builder = defaultBuilder().apply { method = HttpMethod.HEAD; body = "dropped" }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            val body = captures.first().init["body"]
            assertTrue(body == null || body == undefined, "body must be omitted for HEAD")
        }
    }

    @Test
    fun bodyIncludedForPost(): Promise<Unit> {
        val builder = defaultBuilder().apply { method = HttpMethod.POST; body = """{"k":"v"}""" }
        val (req, captures) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { _, _ ->
            assertEquals("""{"k":"v"}""", captures.first().init["body"].unsafeCast<String>())
        }
    }

    // ---------------------------------------------------------------------------
    // Timeout: configured and default values
    // ---------------------------------------------------------------------------

    @Test
    fun defaultTimeoutIsScheduled(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer())),
            fakeTimer = fakeTimer
        )
        return runAndAwait(req) { _, _ ->
            assertEquals(
                WebFetchHttpRequest.DEFAULT_TIMEOUT_IN_SECONDS * 1000,
                fakeTimer.scheduledDelayMs,
                "Default timeout must be ${WebFetchHttpRequest.DEFAULT_TIMEOUT_IN_SECONDS}s"
            )
        }
    }

    @Test
    fun customTimeoutIsScheduled(): Promise<Unit> {
        val builder = defaultBuilder().apply { timeout = 42 }
        val fakeTimer = FakeTimer()
        val (req, _) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer())),
            fakeTimer = fakeTimer
        )
        return runAndAwait(req) { _, _ ->
            assertEquals(42_000, fakeTimer.scheduledDelayMs, "timeout=42 must schedule 42000ms")
        }
    }

    // ---------------------------------------------------------------------------
    // Timeout cleared exactly once on success
    // ---------------------------------------------------------------------------

    @Test
    fun timerClearedExactlyOnceOnSuccess(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer())),
            fakeTimer = fakeTimer
        )
        return runAndAwait(req) { _, _ ->
            assertEquals(1, fakeTimer.cancelCount, "Timer must be cancelled exactly once on success")
        }
    }

    // ---------------------------------------------------------------------------
    // Timeout cleared exactly once on fetch rejection
    // ---------------------------------------------------------------------------

    @Test
    fun timerClearedExactlyOnceOnFetchRejection(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val rejection: Promise<dynamic> = Promise.reject(Exception("network failure"))
        val (req, _) = makeRequest(fetchPromise = rejection, fakeTimer = fakeTimer)
        return runAndAwait(req) { _, errors ->
            assertTrue(errors.isNotEmpty())
            assertEquals(1, fakeTimer.cancelCount, "Timer must be cancelled exactly once on fetch rejection")
        }
    }

    // ---------------------------------------------------------------------------
    // Timeout cleared exactly once on arrayBuffer rejection
    // ---------------------------------------------------------------------------

    @Test
    fun timerClearedExactlyOnceOnArrayBufferRejection(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val failBuffer: () -> Promise<dynamic> = {
            val p: Promise<dynamic> = Promise.reject(Exception("buffer failure"))
            p
        }
        val fakeResponse = makeFakeResponse(
            status = 200,
            buffer = makeJsArrayBuffer(),
            arrayBufferFn = failBuffer
        )
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(fakeResponse),
            fakeTimer = fakeTimer
        )
        return runAndAwait(req) { _, errors ->
            assertTrue(errors.isNotEmpty())
            assertEquals(1, fakeTimer.cancelCount, "Timer must be cancelled exactly once on arrayBuffer rejection")
        }
    }

    // ---------------------------------------------------------------------------
    // Timeout cleared exactly once on cancellation
    // ---------------------------------------------------------------------------

    @Test
    fun timerClearedWhenCancellableManagerCancelled(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val fakeController = FakeAbortController()
        // A never-settling fetch so cancellation races the promise
        val neverPromise: Promise<dynamic> = Promise { _, _ -> }
        val cm = CancellableManager()
        val (req, _) = makeRequest(
            fetchPromise = neverPromise,
            fakeController = fakeController,
            fakeTimer = fakeTimer
        )
        // Execute — publisher won't emit until cancelled
        val values = mutableListOf<HttpResponse>()
        val errors = mutableListOf<Throwable>()
        req.execute(cm).subscribe(cm, onNext = { values.add(it) }, onError = { errors.add(it) })

        // Cancel synchronously
        cm.cancel()

        // The timer canceller must have been called by the cancellation cleanup path.
        assertEquals(1, fakeTimer.cancelCount, "Timer must be cancelled when CancellableManager is cancelled")
        // AbortController.abort() must have been called
        assertEquals(1, fakeController.abortCount, "AbortController.abort() must be called on cancellation")

        return Promise.resolve(Unit)
    }

    // ---------------------------------------------------------------------------
    // Timeout triggers abort on the correct controller
    // ---------------------------------------------------------------------------

    @Test
    fun timeoutFiresAbortOnController(): Promise<Unit> {
        val fakeTimer = FakeTimer()
        val fakeController = FakeAbortController()
        // Promise that only settles after we fire the timer
        var fetchReject: ((Throwable) -> Unit)? = null
        val lazyFetchPromise: Promise<dynamic> = Promise { _, rej -> fetchReject = rej }

        val (req, _) = makeRequest(
            fetchPromise = lazyFetchPromise,
            fakeController = fakeController,
            fakeTimer = fakeTimer
        )

        val deferred = Deferred<Unit>()
        val errors = mutableListOf<Throwable>()
        val cm = CancellableManager()

        req.execute(cm).subscribe(
            cm,
            onNext = { deferred.resolve(Unit) },
            onError = { errors.add(it); deferred.resolve(Unit) }
        )

        // Simulate timeout firing
        fakeTimer.fire()

        // The timer callback calls abortController.abort(), but fetch hasn't resolved yet.
        assertEquals(1, fakeController.abortCount, "Timeout callback must call AbortController.abort()")

        // Now reject the fetch promise to simulate the AbortError propagation
        fetchReject?.invoke(Exception("AbortError"))

        return deferred.promise.then<Unit>({ _ ->
            assertTrue(errors.isNotEmpty(), "Timeout must result in publisher.error")
        }, null)
    }

    // ---------------------------------------------------------------------------
    // Terminal publication at most once (success + duplicate guard)
    // ---------------------------------------------------------------------------

    @Test
    fun publisherEmitsValueAtMostOnce(): Promise<Unit> {
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(200, makeJsArrayBuffer()))
        )
        val values = mutableListOf<HttpResponse>()
        val errors = mutableListOf<Throwable>()
        val deferred = Deferred<Unit>()
        val cm = CancellableManager()

        req.execute(cm).subscribe(
            cm,
            onNext = { values.add(it); deferred.resolve(Unit) },
            onError = { errors.add(it); deferred.resolve(Unit) }
        )

        return deferred.promise.then<Unit>({ _ ->
            assertEquals(1, values.size, "Publisher must emit exactly one value")
            assertTrue(errors.isEmpty())
        }, null)
    }

    // ---------------------------------------------------------------------------
    // Successful response mapped correctly
    // ---------------------------------------------------------------------------

    @Test
    fun successResponsePublished(): Promise<Unit> {
        val bodyBytes = byteArrayOf(0x41, 0x42) // "AB"
        val buffer = makeJsArrayBuffer(*bodyBytes)
        val builder = defaultBuilder().apply { method = HttpMethod.GET }
        val fakeResponse = makeFakeResponse(200, buffer, listOf("content-type" to "text/plain"))
        val (req, _) = makeRequest(
            builder = builder,
            fetchPromise = Promise.resolve<dynamic>(fakeResponse)
        )
        return runAndAwait(req) { values, errors ->
            assertTrue(errors.isEmpty(), "No errors expected; got: $errors")
            val response = values.firstOrNull()
            assertNotNull(response)
            assertEquals(200, response.statusCode)
            assertEquals(mapOf("content-type" to "text/plain"), response.headers)
            assertEquals(bodyBytes.toList(), response.bodyByteArray?.toList())
            assertEquals(HttpResponse.ResponseSource.UNKNOWN, response.source)
        }
    }

    // ---------------------------------------------------------------------------
    // Non-2xx response published as a value (not error)
    // ---------------------------------------------------------------------------

    @Test
    fun non2xxResponsePublishedAsValue(): Promise<Unit> {
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(makeFakeResponse(404, makeJsArrayBuffer()))
        )
        return runAndAwait(req) { values, errors ->
            assertTrue(errors.isEmpty(), "Non-2xx must NOT be an error at the fetch layer")
            assertEquals(404, values.firstOrNull()?.statusCode)
        }
    }

    // ---------------------------------------------------------------------------
    // Fetch rejection → publisher.error
    // ---------------------------------------------------------------------------

    @Test
    fun fetchRejectionSetsPublisherError(): Promise<Unit> {
        val rejection: Promise<dynamic> = Promise.reject(Exception("network failure"))
        val (req, _) = makeRequest(fetchPromise = rejection)
        return runAndAwait(req) { values, errors ->
            assertTrue(values.isEmpty())
            assertTrue(errors.isNotEmpty(), "publisher.error must be set on fetch rejection")
        }
    }

    // ---------------------------------------------------------------------------
    // arrayBuffer() failure → publisher.error (single .catch covers it)
    // ---------------------------------------------------------------------------

    @Test
    fun arrayBufferRejectionSetsPublisherError(): Promise<Unit> {
        val failBuffer: () -> Promise<dynamic> = {
            val p: Promise<dynamic> = Promise.reject(Exception("buffer failure"))
            p
        }
        val fakeResponse = makeFakeResponse(
            status = 200,
            buffer = makeJsArrayBuffer(),
            arrayBufferFn = failBuffer
        )
        val (req, _) = makeRequest(
            fetchPromise = Promise.resolve<dynamic>(fakeResponse)
        )
        return runAndAwait(req) { values, errors ->
            assertTrue(values.isEmpty())
            assertTrue(errors.isNotEmpty(), "publisher.error must be set when arrayBuffer() rejects")
        }
    }

    // ---------------------------------------------------------------------------
    // Native DOMException AbortError — name and message preserved
    // ---------------------------------------------------------------------------

    @Test
    fun domExceptionAbortErrorPreservesNameAndMessage(): Promise<Unit> {
        // Construct a real DOMException with AbortError name (available in Chrome/Firefox/Safari).
        // If DOMException is unavailable, the test verifies graceful fallback.
        val abortError: dynamic = try {
            js("new DOMException('The operation was aborted.', 'AbortError')")
        } catch (@Suppress("SwallowedException") e: Throwable) {
            null
        }

        if (abortError == null) {
            // Very old engine without DOMException — skip assertion body but pass the test.
            return Promise.resolve(Unit)
        }

        // Build a fetch that rejects with the native DOMException.
        // Use a Promise constructor to avoid pre-casting the DOMException to Throwable,
        // which would route it through Kotlin's Throwable path before dynamicToThrowable sees it.
        val rejection: Promise<dynamic> = Promise { _, reject ->
            reject(abortError.unsafeCast<Throwable>())
        }
        val (req, _) = makeRequest(fetchPromise = rejection)
        return runAndAwait(req) { _, errors ->
            val err = errors.firstOrNull()
            assertNotNull(err)
            // dynamicToThrowable must have wrapped the DOMException in JsFetchError because
            // its `name` is "AbortError" (non-generic), not the plain "Error" name that
            // Kotlin uses for wrapped exceptions.
            val jsFetchErr = err as? JsFetchError
            assertNotNull(jsFetchErr, "DOMException should be wrapped in JsFetchError; got ${err::class.simpleName}")
            assertEquals("AbortError", jsFetchErr.jsName)
            assertTrue(jsFetchErr.jsMessage.isNotEmpty(), "DOMException message must not be empty")
            // Original JS value is retained in jsCause
            val nameFromCause: String = jsFetchErr.jsCause.name.unsafeCast<String>()
            assertEquals("AbortError", nameFromCause)
        }
    }

    // ---------------------------------------------------------------------------
    // Timer cleared on synchronous setup throw
    // ---------------------------------------------------------------------------

    @Test
    fun timerClearedOnSynchronousSetupThrow() {
        val fakeTimer = FakeTimer()
        // Trigger a synchronous throw during setup by making the fetch fn throw
        val throwingFetch: (String, dynamic) -> Promise<dynamic> = { _, _ ->
            throw Exception("sync throw in fetchFn")
        }
        val fakeController = FakeAbortController()
        val request = WebFetchHttpRequest(
            requestBuilder = defaultBuilder(),
            fetchFn = throwingFetch,
            abortControllerFactory = { fakeController.factory() },
            timerScheduler = fakeTimer.scheduler,
            timerCanceller = fakeTimer.canceller
        )
        val errors = mutableListOf<Throwable>()
        val cm = CancellableManager()
        request.execute(cm).subscribe(cm, onNext = {}, onError = { errors.add(it) })

        assertTrue(errors.isNotEmpty(), "Synchronous throw must set publisher.error")
        assertEquals(1, fakeTimer.cancelCount, "Timer must be cancelled on synchronous setup throw")
    }
}
