package com.mirego.trikot.http.web

import com.mirego.trikot.http.HttpRequest
import com.mirego.trikot.http.HttpResponse
import com.mirego.trikot.http.RequestBuilder
import com.mirego.trikot.http.exception.HttpFetchKeepAliveNotAvailableException
import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.streams.reactive.Publishers
import org.reactivestreams.Publisher
import kotlin.js.Promise

/**
 * [HttpRequest] implementation that uses the browser Fetch API.
 *
 * Selected when [RequestBuilder.useFetchAPI] is `true`. Key behaviours:
 *
 * **keepAlive:** [RequestBuilder.keepAlive] is forwarded to `RequestInit.keepalive` so the
 * browser may complete the request even after page unload (e.g. bookmark pings).
 *
 * **Cancellation:** An `AbortController` is created and its `signal` is attached to the
 * `RequestInit`. Cancelling the [CancellableManager] calls `AbortController.abort()`, which
 * causes the in-flight `fetch()` Promise to reject with an `AbortError` `DOMException`.
 * On very old browsers that do not support `AbortController`, cancellation is a silent no-op.
 *
 * **Timeout:** Mirrors the XHR timeout contract — a per-request [RequestBuilder.timeout] (in
 * seconds) or the [DEFAULT_TIMEOUT_IN_SECONDS] fallback. The timeout calls
 * `AbortController.abort()` on the same controller, so the in-flight fetch rejects with
 * `AbortError`, which propagates to `publisher.error` via the single `.catch` handler.
 *
 * **Non-2xx responses:** Fetch resolves (not rejects) for HTTP error statuses. The response is
 * published as a normal [HttpResponse] value so upstream callers (e.g. `HttpRequestPublisher`)
 * can inspect [HttpResponse.statusCode] and throw [com.mirego.trikot.http.HttpResponseException]
 * when appropriate — exactly as the XHR path does.
 *
 * **Terminal safety:** Terminal state (value or error on [publisher]) is written exactly once.
 * A single atomic `done` flag guards all paths. Cleanup ([AbortController] abort + timer
 * cancellation) is idempotent and always runs before any terminal write. The `.catch` at the
 * end of the chain is the **single owner** of the error path; the success path is the single
 * owner of the value path. Neither path is reachable after the other has fired.
 *
 * **Promise chain:** `fetch → response.arrayBuffer() → response construction/publication`.
 * The entire chain is `fetchPromise.then(onResponse).catch(onAnyError)`.
 * - `onResponse` returns `response.arrayBuffer().then(onBuffer)`. Any synchronous throw in
 *   `onResponse` is caught by the outer `.catch`. Any rejection from `arrayBuffer()` or a
 *   synchronous throw in `onBuffer` propagates out of `onResponse`'s returned Promise and is
 *   caught by the same `.catch`. There is no second error handler inside `onResponse`.
 * - `onAnyError` is therefore the **unique** error terminal for every failure mode.
 *
 * **Body:** Omitted for GET and HEAD (browsers reject a body on those methods).
 *
 * @param requestBuilder          The original [RequestBuilder] describing this request.
 * @param fetchFn                 Injectable fetch implementation for testing.
 * @param abortControllerFactory  Injectable [AbortController] factory for testing.
 * @param timerScheduler          Injectable timer scheduler (`setTimeout` equivalent).
 * @param timerCanceller          Injectable timer canceller (`clearTimeout` equivalent).
 */
internal class WebFetchHttpRequest(
    private val requestBuilder: RequestBuilder,
    internal val fetchFn: ((String, dynamic) -> Promise<dynamic>)? = null,
    private val abortControllerFactory: AbortControllerFactory = defaultAbortControllerFactory,
    private val timerScheduler: TimerScheduler = defaultTimerScheduler,
    private val timerCanceller: TimerCanceller = defaultTimerCanceller,
    private val keepAliveSupportChecker: KeepAliveSupportChecker = defaultKeepAliveSupportChecker
) : HttpRequest {

    companion object {
        internal const val DEFAULT_TIMEOUT_IN_SECONDS = 30
    }

    override fun execute(cancellableManager: CancellableManager): Publisher<HttpResponse> {
        val publisher = Publishers.behaviorSubject<HttpResponse>()

        // `done` prevents duplicate terminal writes if cleanup races occur.
        var done = false
        var timerId: dynamic = null
        var abortController: dynamic = null

        fun cleanup() {
            // Idempotent: clearing a null/already-cleared timer is harmless.
            if (timerId != null) {
                timerCanceller(timerId)
                timerId = null
            }
        }

        fun terminalValue(response: HttpResponse) {
            if (done) return
            done = true
            cleanup()
            publisher.value = response
        }

        fun terminalError(error: Throwable) {
            if (done) return
            done = true
            cleanup()
            publisher.error = error
        }

        try {
            val method = requestBuilder.method.toString()
            val url = requestBuilder.buildUrl()
            val timeoutMs = (requestBuilder.timeout ?: DEFAULT_TIMEOUT_IN_SECONDS) * 1000

            // AbortController for cancellation + timeout.
            abortController = abortControllerFactory()
            val signal: dynamic = abortController?.signal

            // Timeout: schedule abort via the same AbortController.
            if (abortController != null) {
                timerId = timerScheduler(timeoutMs) {
                    abortController.abort()
                }
            }

            // Register cancellation — clears timeout so it doesn't double-fire after cancel.
            if (abortController != null) {
                cancellableManager.add {
                    cleanup()
                    abortController.abort()
                }
            }

            // Build and fire the fetch call.
            val fetchPromise = browserFetch(
                url = url,
                method = method,
                headers = requestBuilder.headers,
                body = requestBuilder.body,
                keepAlive = requestBuilder.keepAlive,
                signal = signal,
                fetchFn = fetchFn,
                keepAliveSupportChecker = keepAliveSupportChecker
            )

            // Chain: fetch resolves → arrayBuffer → build response → publish.
            //
            // Design: `.then(onResponse)` returns the Promise from `arrayBuffer().then(onBuffer)`.
            // Any synchronous throw from `onResponse` or `onBuffer`, AND any rejection from
            // `arrayBuffer()`, all flow into the single `.catch(onAnyError)`.
            // There is no inner rejection handler — the catch owns all error paths.
            fetchPromise
                .then<dynamic> { response: dynamic ->
                    // Synchronous throws here (e.g. null-access) propagate to .catch.
                    response.arrayBuffer().then<dynamic> { buffer: dynamic ->
                        // Synchronous throws here (e.g. in WebFetchHttpResponse constructor
                        // or parseResponseHeaders) propagate to .catch via the Promise chain.
                        val httpResponse = WebFetchHttpResponse(
                            jsStatus = response.status,
                            jsHeaders = response.headers,
                            jsBuffer = buffer
                        )
                        terminalValue(httpResponse)
                        null
                    }
                }
                .catch { error: dynamic ->
                    val throwable = dynamicToThrowable(error)
                    terminalError(
                        if (requestBuilder.keepAlive && throwable.isKeepAliveRejection()) {
                            HttpFetchKeepAliveNotAvailableException()
                        } else {
                            throwable
                        }
                    )
                }
        } catch (error: Throwable) {
            // Synchronous setup failures (e.g. buildUrl throws) — cleanup already in a
            // consistent state since the promise chain has not started.
            terminalError(error)
        }

        return publisher
    }
}
