// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

import org.bukkit.event.Cancellable
import org.bukkit.event.Event

/**
 * A drop event dispatched synchronously on the server thread on Paper or the global region thread on Folia.
 *
 * Listeners run inline. Do not block or access world, inventory, or player state owned by another thread.
 * Use the appropriate Paper or Folia scheduler to do that work. [drop] is a snapshot, not a live handle.
 * Notifications describe a logical transition, not confirmation that scheduled region work has finished.
 */
public abstract class MannaDropEvent(
    public val drop: DropEventSnapshot,
) : Event()

/** A veto before the operation named by the concrete event. */
public abstract class MannaCancellableDropEvent(
    drop: DropEventSnapshot,
) : MannaDropEvent(drop),
    Cancellable {
    private var cancelled: Boolean = false

    final override fun isCancelled(): Boolean = cancelled

    final override fun setCancelled(cancel: Boolean) {
        cancelled = cancel
    }
}
