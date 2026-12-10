package dev.roxandi.manna.architecture

import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Test

class ArchitectureSmokeTest {
    @Test
    fun `Konsist is on the test classpath`() {
        assertDoesNotThrow { Class.forName("com.lemonappdev.konsist.api.Konsist") }
    }
}
