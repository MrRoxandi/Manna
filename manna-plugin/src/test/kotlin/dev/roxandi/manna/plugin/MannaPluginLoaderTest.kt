// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin

import io.papermc.paper.plugin.loader.PluginLoader
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MannaPluginLoaderTest {
    @Test
    fun `the loader is a Paper plugin loader`() {
        assertTrue(PluginLoader::class.java.isAssignableFrom(MannaPluginLoader::class.java))
    }
}
