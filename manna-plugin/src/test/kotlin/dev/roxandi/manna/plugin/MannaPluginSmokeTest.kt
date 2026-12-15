// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MannaPluginSmokeTest {
    @Test
    fun `the startup message carries the plugin version`() {
        assertEquals("Manna 0.1.0 enabled", startupMessage("0.1.0"))
    }

    @Test
    fun `the startup message falls back when the version is missing or blank`() {
        assertEquals("Manna unknown enabled", startupMessage(null))
        assertEquals("Manna unknown enabled", startupMessage("  "))
    }

    @Test
    fun `the manifest version is read without a running server`() {
        assertDoesNotThrow { versionFromManifest(String::class.java) }
    }
}
