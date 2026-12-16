package com.mirego.trikot.endoscope.viewmodels

import com.mirego.trikot.streams.reactive.BehaviorSubject
import com.mirego.trikot.streams.reactive.ConcretePublisher
import com.mirego.trikot.streams.reactive.JustPublisher
import com.mirego.trikot.streams.reactive.ReadablePublisher
import org.reactivestreams.Publisher

public sealed interface PublisherSnapshot<out T> {
    public data class Value<T>(
        val value: T,
    ) : PublisherSnapshot<T>

    public data object Stream : PublisherSnapshot<Nothing>
}

public fun <T> Publisher<T>.endoscopeCurrentValue(): PublisherSnapshot<T> =
    when (this) {
        is ReadablePublisher<T> -> currentValue?.let { PublisherSnapshot.Value(it) } ?: PublisherSnapshot.Stream
        is BehaviorSubject<T> -> value?.let { PublisherSnapshot.Value(it) } ?: PublisherSnapshot.Stream
        is ConcretePublisher<T> -> publisher.endoscopeCurrentValue()
        is JustPublisher<T> -> {
            val items = values
            if (items is List<T> && items.isNotEmpty()) PublisherSnapshot.Value(items.last()) else PublisherSnapshot.Stream
        }
        else -> PublisherSnapshot.Stream
    }

internal fun <T> Publisher<T>.endoscopeValueOrNull(): T? = (endoscopeCurrentValue() as? PublisherSnapshot.Value<T>)?.value
