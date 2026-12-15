// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.addon

/**
 * The extensions of the content vocabulary that are known while Manna compiles its content.
 *
 * Manna registers this service when the plugin loads, so an addon that declares Manna as its dependency can add its
 * [MannaExtension] in its own load step and the words are known before the first content compilation. An extension
 * added later applies after `/manna reload`.
 */
public interface MannaVocabulary {
    /** The extensions in registration order. */
    public val extensions: List<MannaExtension>

    /** Adds [extension]; a second addition of the same one changes nothing. */
    public fun add(extension: MannaExtension)

    /** Removes [extension], for a plugin that disables while Manna stays enabled. */
    public fun remove(extension: MannaExtension)
}
