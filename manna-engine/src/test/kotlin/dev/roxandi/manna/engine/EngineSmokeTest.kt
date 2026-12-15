// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class EngineSmokeTest {
    @Test
    fun `Quill is on the classpath`() {
        assertDoesNotThrow { Class.forName("dev.roxandi.quill.core.Clock") }
    }

    @Test
    fun `Paper is not on the classpath`() {
        assertThrows(ClassNotFoundException::class.java) { Class.forName("org.bukkit.Bukkit") }
    }
}
