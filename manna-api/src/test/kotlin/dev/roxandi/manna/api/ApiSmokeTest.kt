// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class ApiSmokeTest {
    @Test
    fun `the module compiles against the Paper API`() {
        assertDoesNotThrow { Class.forName("org.bukkit.Bukkit") }
    }
}
