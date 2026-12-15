// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

/**
 * A kind of container a drop can use: where the loot lives and who renders it (DSL section 3.2).
 *
 * The core registers `virtual`; `furniture` is served by a [ContainerProvider]. An addon may
 * register another type and refer to it from `container.type`.
 */
public interface ContainerType
