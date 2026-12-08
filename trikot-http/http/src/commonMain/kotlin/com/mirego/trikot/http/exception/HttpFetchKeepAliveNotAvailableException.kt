package com.mirego.trikot.http.exception

/**
 * Raised by the JS Fetch HTTP implementation when a request explicitly asks for
 * `keepalive = true`, but the current runtime does not expose Fetch keepalive
 * support.
 */
class HttpFetchKeepAliveNotAvailableException : Throwable()
