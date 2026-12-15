// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.discord

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DiscordSmokeTest {
    @Test
    fun `Quill comes in through the engine`() {
        assertDoesNotThrow { Class.forName("dev.roxandi.quill.core.Clock") }
    }

    @Test
    fun `Paper is not on the classpath`() {
        assertThrows(ClassNotFoundException::class.java) { Class.forName("org.bukkit.Bukkit") }
    }
}
