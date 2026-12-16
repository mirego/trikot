package com.mirego.trikot.streams.reactive

import org.reactivestreams.Publisher

interface ReadablePublisher<T> : Publisher<T> {
    val currentValue: T?
}
