// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

/**
 * Chooses the spawn point of a drop (R-LOC-01).
 *
 * The core registers the providers described by the `locations` category; a bridge may register one
 * that consults its own plugin, for example a region based provider. Each registered provider becomes
 * a reference usable in `locations:`.
 */
public interface LocationProvider
