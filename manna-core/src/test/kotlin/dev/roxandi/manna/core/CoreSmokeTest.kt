package dev.roxandi.manna.core

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class CoreSmokeTest {
    @Test
    fun `the Paper API and MockBukkit are on the test classpath`() {
        assertDoesNotThrow { Class.forName("org.bukkit.Bukkit") }
        assertDoesNotThrow { Class.forName("org.mockbukkit.mockbukkit.MockBukkit") }
    }
}
