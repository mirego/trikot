package com.mirego.trikot.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class RequestBuilderTest {

    @Test
    fun useFetchAPIDefaultsFalse() {
        val builder = RequestBuilder()
        assertFalse(builder.useFetchAPI, "useFetchAPI must default to false")
    }

    @Test
    fun keepAliveDefaultsFalse() {
        val builder = RequestBuilder()
        assertFalse(builder.keepAlive, "keepAlive must default to false")
    }

    @Test
    fun useFetchAPICanBeSetTrue() {
        val builder = RequestBuilder()
        builder.useFetchAPI = true
        assertEquals(true, builder.useFetchAPI)
    }

    @Test
    fun keepAliveCanBeSetTrue() {
        val builder = RequestBuilder()
        builder.keepAlive = true
        assertEquals(true, builder.keepAlive)
    }

    @Test
    fun useFetchAPIAndKeepAliveAreIndependent() {
        val builder = RequestBuilder()
        builder.useFetchAPI = true
        assertFalse(builder.keepAlive, "keepAlive must remain false when only useFetchAPI is set")
    }

    @Test
    fun existingPropertiesUnaffected() {
        val builder = RequestBuilder()
        // Verify existing defaults are undisturbed by the new properties.
        assertNull(builder.baseUrl)
        assertNull(builder.path)
        assertEquals(HttpMethod.GET, builder.method)
        assertNull(builder.timeout)
        assertFalse(builder.useFetchAPI)
        assertFalse(builder.keepAlive)
    }
}
