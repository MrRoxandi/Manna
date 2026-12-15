// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.addon.MannaExtension
import dev.roxandi.manna.api.addon.MannaVocabulary
import java.util.concurrent.CopyOnWriteArrayList

/** The extensions addons register during plugin load, live so a reload sees later additions. */
internal class Vocabulary : MannaVocabulary {
    private val registered = CopyOnWriteArrayList<MannaExtension>()

    override val extensions: List<MannaExtension> get() = registered.toList()

    override fun add(extension: MannaExtension) {
        registered.addIfAbsent(extension)
    }

    override fun remove(extension: MannaExtension) {
        registered.remove(extension)
    }
}
