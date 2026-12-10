package dev.roxandi.manna.api

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class ApiSmokeTest {
    @Test
    fun `the module compiles against the Paper API`() {
        assertDoesNotThrow { Class.forName("org.bukkit.Bukkit") }
    }
}
