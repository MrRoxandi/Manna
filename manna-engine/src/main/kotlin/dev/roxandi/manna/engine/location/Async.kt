// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * A failed query becomes a `null` answer, so a lost chunk or a throwing bridge answers "no answer" instead of breaking
 * the chain of a search. Only an exception means "no answer": an error, such as [OutOfMemoryError], is an error of the
 * server and is rethrown on the thread that completes the future.
 */
internal fun <T> CompletableFuture<T>.guard(): CompletableFuture<T?> =
    thenApply<T?> { it }
        .exceptionally { error: Throwable ->
            val cause = if (error is CompletionException) error.cause else error
            if (cause is Exception) null else throw error
        }
