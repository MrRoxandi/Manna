// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

/**
 * What the content compiler knows about the world outside the files. The tests and `validateContent` pass their own
 * values; the plugin passes what the server has.
 */
public data class MannaEnvironment(
    /** The variables of `env:NAME` in `config.yml`; a missing name becomes an empty text (Q-20). */
    public val variables: Map<String, String> = System.getenv(),
    /** The worlds the server has, or null when the check of MN-LOC-002 cannot run. */
    public val knownWorlds: Set<String>? = null,
    /** The height of the world, or null when MN-CAR-001 cannot check the top of the border. */
    public val worldMaxHeight: Int? = null,
    /** Enabled plugins and their versions for pack requirements (R-CFG-03). */
    public val dependencies: Map<String, String?> = emptyMap(),
)
