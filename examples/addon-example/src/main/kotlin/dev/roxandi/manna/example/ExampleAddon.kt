// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.example

import dev.roxandi.manna.api.addon.MannaVocabulary
import org.bukkit.plugin.java.JavaPlugin

/** Registers [MoonExtension] while the plugins load, before Manna compiles its content. */
public open class ExampleAddon : JavaPlugin() {
    override fun onLoad() {
        val vocabulary = server.servicesManager.load(MannaVocabulary::class.java)
        checkNotNull(vocabulary) { "Manna is not installed" }.add(MoonExtension(server))
    }
}
