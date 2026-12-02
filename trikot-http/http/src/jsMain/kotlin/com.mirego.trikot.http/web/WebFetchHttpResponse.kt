package com.mirego.trikot.http.web

import com.mirego.trikot.http.HttpResponse
import com.mirego.trikot.http.NativeBodyStringHttpResponse
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array

/**
 * [HttpResponse] implementation backed by a resolved Fetch API `Response`.
 *
 * - [statusCode] is the HTTP status integer (e.g. 200, 404).
 * - [headers] is parsed from the response `Headers` iterator.
 * - [bodyByteArray] is derived from the response `ArrayBuffer`.
 * - [nativeBodyString] uses the same native [decodeUtf8Body] path as [WebHttpResponse].
 * - [source] is [HttpResponse.ResponseSource.UNKNOWN], matching the XHR implementation.
 *   The browser does not expose whether a response came from the network or a service-worker
 *   cache in a way we can reliably map to [HttpResponse.ResponseSource], so we match the XHR
 *   contract and report [HttpResponse.ResponseSource.UNKNOWN].
 */
internal class WebFetchHttpResponse(
    jsStatus: dynamic,
    jsHeaders: dynamic,
    jsBuffer: dynamic
) : HttpResponse, NativeBodyStringHttpResponse {

    private val responseBuffer: ArrayBuffer? = jsBuffer?.unsafeCast<ArrayBuffer>()

    override val statusCode: Int = (jsStatus as? Number)?.toInt() ?: 0

    override val headers: Map<String, String> = parseResponseHeaders(jsHeaders)

    override val bodyByteArray: ByteArray? by lazy {
        responseBuffer?.let { buffer ->
            Int8Array(buffer, 0, buffer.byteLength).unsafeCast<ByteArray>()
        }
    }

    override val nativeBodyString: String? by lazy {
        responseBuffer?.let { decodeUtf8Body(it) }
    }

    override val source: HttpResponse.ResponseSource = HttpResponse.ResponseSource.UNKNOWN
}
