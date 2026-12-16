// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.api.event

/** Immutable drop identity and target coordinates, independent of any loaded world or live crate entity. */
public data class DropEventSnapshot(
    public val id: String,
    public val typeId: String,
    public val tier: String,
    public val world: String,
    public val x: Double,
    public val y: Double,
    public val z: Double,
)
