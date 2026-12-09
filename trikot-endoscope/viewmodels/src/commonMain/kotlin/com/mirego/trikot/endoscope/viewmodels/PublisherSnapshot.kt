package com.mirego.trikot.endoscope.viewmodels

import com.mirego.trikot.streams.cancellable.CancellableManager
import com.mirego.trikot.streams.reactive.subscribe
import org.reactivestreams.Publisher

public sealed interface PublisherSnapshot<out T> {
    public data class Value<T>(
        val value: T,
    ) : PublisherSnapshot<T>

    public data object Stream : PublisherSnapshot<Nothing>
}

public fun <T> Publisher<T>.endoscopeCurrentValue(): PublisherSnapshot<T> {
    var captured: Any? = null
    var received = false
    val cancellableManager = CancellableManager()
    subscribe(cancellableManager) { value ->
        if (!received) {
            captured = value
            received = true
        }
    }
    cancellableManager.cancel()
    @Suppress("UNCHECKED_CAST")
    return if (received) PublisherSnapshot.Value(captured as T) else PublisherSnapshot.Stream
}

internal fun <T> Publisher<T>.endoscopeValueOrNull(): T? = (endoscopeCurrentValue() as? PublisherSnapshot.Value<T>)?.value

internal fun <T> Publisher<T>.endoscopeValueOr(fallback: T): T = endoscopeValueOrNull() ?: fallback
