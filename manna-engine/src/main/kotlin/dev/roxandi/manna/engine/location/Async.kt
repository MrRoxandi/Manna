package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture

/**
 * A failed query becomes a `null` answer, so a lost chunk or a throwing bridge rejects one candidate instead of
 * breaking the chain of a search.
 */
internal fun <T> CompletableFuture<T>.guard(): CompletableFuture<T?> =
    handle { value, error ->
        when {
            error != null -> null
            else -> value
        }
    }
