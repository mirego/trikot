package com.mirego.trikot.http.web

import com.mirego.trikot.http.exception.HttpFetchKeepAliveNotAvailableException
import kotlin.js.Promise

/**
 * Thin `dynamic`-typed wrappers for the browser Fetch API.
 *
 * We avoid a compile-time dependency on `org.jetbrains.kotlin-wrappers:kotlin-browser` by using
 * Kotlin/JS `dynamic` interop. The Fetch Living Standard guarantees the shape of `fetch`,
 * `RequestInit`, `Response`, and `Headers` in every modern browser.
 */

// ---------------------------------------------------------------------------
// Injectable seams (internal — not public API)
// ---------------------------------------------------------------------------

/**
 * Creates an `AbortController` instance. Injectable for tests.
 *
 * Returns `null` when `AbortController` is unavailable (very old engines).
 */
internal typealias AbortControllerFactory = () -> dynamic

internal val defaultAbortControllerFactory: AbortControllerFactory = {
    try {
        js("new AbortController()")
    } catch (@Suppress("SwallowedException") e: Throwable) {
        null
    }
}

/**
 * Schedules a one-shot timer. Returns an opaque timer ID.
 * Injectable for tests (avoids real `setTimeout`).
 */
internal typealias TimerScheduler = (delayMs: Int, callback: () -> Unit) -> dynamic

internal val defaultTimerScheduler: TimerScheduler = { delayMs, callback ->
    js("setTimeout(callback, delayMs)")
}

/**
 * Cancels a timer previously returned by [TimerScheduler].
 * Injectable for tests (avoids real `clearTimeout`).
 */
internal typealias TimerCanceller = (timerId: dynamic) -> Unit

internal val defaultTimerCanceller: TimerCanceller = { timerId ->
    js("clearTimeout(timerId)")
}

/**
 * Runtime Fetch keepalive support check.
 *
 * This mirrors the previous Jasper web background request capability check: if
 * the `keepalive` property cannot be observed on a Request object, the platform
 * is treated as unable to send Fetch keepalive requests.
 */
internal typealias KeepAliveSupportChecker = () -> Boolean

private var cachedFetchKeepAliveSupport: Boolean? = null

internal val defaultKeepAliveSupportChecker: KeepAliveSupportChecker = {
    cachedFetchKeepAliveSupport ?: try {
        val request: dynamic = js("new Request('file:///')")
        request.keepalive is Boolean
    } catch (@Suppress("SwallowedException") e: Throwable) {
        false
    }.also { isSupported ->
        cachedFetchKeepAliveSupport = isSupported
    }
}

// ---------------------------------------------------------------------------
// Fetch invocation
// ---------------------------------------------------------------------------

/**
 * Build a Fetch `RequestInit`-shaped JS object and invoke the browser `fetch` global.
 *
 * Rules:
 * - Body is **omitted** for GET and HEAD (browsers reject a body on those methods).
 * - `keepalive` is forwarded unconditionally from [keepAlive].
 * - [signal] (from an `AbortController`) is attached when non-null so callers can cancel.
 *
 * @param url       Request URL string.
 * @param method    HTTP method string (e.g. `"GET"`, `"POST"`).
 * @param headers   Request headers as a plain string map.
 * @param body      Optional body; ignored when [method] is `GET` or `HEAD`.
 * @param keepAlive Value for `RequestInit.keepalive`.
 * @param signal    Optional AbortSignal (from `AbortController.signal`); `null` for no signal.
 * @param fetchFn   Injectable fetch function (default: browser global `fetch`). Accepts the
 *                  constructed JS `init` object so tests can capture and inspect it.
 * @return A `Promise` resolving to the browser `Response` (typed as `dynamic`).
 */
internal fun browserFetch(
    url: String,
    method: String,
    headers: Map<String, String>,
    body: Any?,
    keepAlive: Boolean,
    signal: dynamic = null,
    fetchFn: ((String, dynamic) -> Promise<dynamic>)? = null,
    keepAliveSupportChecker: KeepAliveSupportChecker = defaultKeepAliveSupportChecker
): Promise<dynamic> {
    if (keepAlive && !keepAliveSupportChecker()) {
        throw HttpFetchKeepAliveNotAvailableException()
    }

    val jsHeaders: dynamic = js("{}")
    for ((key, value) in headers) {
        jsHeaders[key] = value
    }

    val init: dynamic = js("{}")
    init["method"] = method
    init["headers"] = jsHeaders
    init["keepalive"] = keepAlive

    // GET and HEAD must not carry a body — browsers reject the request otherwise.
    val upperMethod = method.uppercase()
    if (upperMethod != "GET" && upperMethod != "HEAD" && body != null) {
        init["body"] = body
    }

    if (signal != null) {
        init["signal"] = signal
    }

    return if (fetchFn != null) {
        fetchFn(url, init)
    } else {
        @Suppress("UnsafeCastFromDynamic")
        js("fetch(url, init)").unsafeCast<Promise<dynamic>>()
    }
}

// ---------------------------------------------------------------------------
// Response header parsing
// ---------------------------------------------------------------------------

/**
 * Parse the `Headers` object from a dynamic Fetch `Response` into a [Map].
 *
 * The browser `Headers.entries()` returns an ES6 iterator whose `next()` calls yield
 * `{ value: [name, value], done: false }` until exhausted.
 */
internal fun parseResponseHeaders(jsHeaders: dynamic): Map<String, String> {
    val result = mutableMapOf<String, String>()
    val iterator = jsHeaders.entries()
    var next = iterator.next()
    while (next.done != true) {
        val pair = next.value
        val name = pair[0].unsafeCast<String>()
        val value = pair[1].unsafeCast<String>()
        result[name] = value
        next = iterator.next()
    }
    return result
}

// ---------------------------------------------------------------------------
// Error wrapping
// ---------------------------------------------------------------------------

/**
 * A Kotlin [Throwable] that wraps a JS error-like `dynamic` value and preserves its
 * `name` and `message` properties (e.g. a browser `DOMException` or `Error`).
 *
 * This is internal to the Fetch implementation — consumers see it as a plain [Throwable].
 * The original `dynamic` value is kept in [jsCause] for callers that need to inspect it
 * further (e.g. to detect `AbortError` by name).
 */
internal class JsFetchError(
    /** `error.name` if present, e.g. `"AbortError"`, `"TypeError"`. */
    val jsName: String,
    /** `error.message` if present. */
    val jsMessage: String,
    /** The original JS dynamic value. Retained for identity and instanceof checks. */
    val jsCause: dynamic
) : Exception("$jsName: $jsMessage")

internal fun Throwable.isKeepAliveRejection(): Boolean {
    val jsFetchError = this as? JsFetchError ?: return false
    return jsFetchError.jsName == "TypeError" && jsFetchError.jsMessage.contains("keepalive", ignoreCase = true)
}

/**
 * Coerce a dynamic JS error value into a [Throwable].
 *
 * Priority:
 * 1. If [error] is already a Kotlin [Throwable] that is **not** a JS native Error/DOMException
 *    (i.e. it is a true Kotlin class, identifiable because it has no `name` property that
 *    differs from its constructor name), return it as-is to preserve identity.
 * 2. If [error] has a `name` string property (JS `Error`, `DOMException`, etc.) **and** that
 *    name is not the generic Kotlin-generated name, wrap it in [JsFetchError] to preserve
 *    `name`, `message`, and the original dynamic value.
 * 3. If [error] is a Kotlin [Throwable] without useful JS name/message, return as-is.
 * 4. Fallback: stringify.
 *
 * The key invariant: native JS `Error` / `DOMException` objects have a `name` property that
 * is NOT `"Error"` for specific subtypes (e.g. `"AbortError"`, `"TypeError"`). We use the
 * presence of a non-trivial `name` to decide to wrap in [JsFetchError] rather than passing
 * through. This prevents losing the structured name/message on DOMException.
 *
 * This function never performs a forced cast of a non-Kotlin value to [Throwable].
 */
@Suppress("UnsafeCastFromDynamic")
internal fun dynamicToThrowable(error: dynamic): Throwable {
    // Try to extract JS name/message first, before the Throwable check.
    // DOMException and named Error objects have a non-null `name` string property.
    val nameJs: dynamic = try { error?.name } catch (@Suppress("SwallowedException") e: Throwable) { null }
    val messageJs: dynamic = try { error?.message } catch (@Suppress("SwallowedException") e: Throwable) { null }

    if (nameJs != null && messageJs != null) {
        val name: String? = try { nameJs.unsafeCast<String>() } catch (@Suppress("SwallowedException") e: Throwable) { null }
        val message: String? = try { messageJs.unsafeCast<String>() } catch (@Suppress("SwallowedException") e: Throwable) { null }
        if (name != null && message != null) {
            // If this is also a Kotlin Throwable (Kotlin exception that crossed a Promise
            // boundary), only wrap it if its JS name is NOT "Error" (the generic JS Error
            // name that Kotlin uses for wrapped exceptions). Specific names like "AbortError"
            // mean it's a native DOMException worth wrapping.
            val isKotlinThrowable = error is Throwable
            if (!isKotlinThrowable || name != "Error") {
                return JsFetchError(jsName = name, jsMessage = message, jsCause = error)
            }
            // Generic Kotlin-wrapped Error — fall through to return as Throwable.
            if (isKotlinThrowable) return error.unsafeCast<Throwable>()
        }
    }

    // A plain Kotlin exception with no useful JS name: return as-is.
    if (error is Throwable) return error.unsafeCast<Throwable>()

    // Fallback: stringify unknown value.
    val str = try { js("String(error)").unsafeCast<String>() } catch (@Suppress("SwallowedException") e: Throwable) { "Unknown JS error" }
    return Exception(str)
}
