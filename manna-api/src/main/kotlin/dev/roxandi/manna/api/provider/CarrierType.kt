// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

/**
 * The way a custom carrier moves while its drop falls (R-CAR-02). The core draws and protects the crate; a type only
 * says where it is. An addon names its types in `MannaExtension.carriers`, and `carrier.type` refers to them.
 */
public fun interface CarrierType {
    /**
     * The height of the crate above the landing point, negative below it. [progress] goes from 0 to 1 over the fall,
     * and [distance] is `carrier.from_height` in blocks. Called on the main thread or the Folia coordinator.
     */
    public fun heightAt(
        progress: Double,
        distance: Double,
    ): Double
}
