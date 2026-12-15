// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package manna.build

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CoverageConfigTest {
    private val config =
        CoverageConfig.parse(
            """
            # comment
            [default]
            line = 85
            branch = 75

            [modules."manna-engine"]
            line = 95   # trailing comment
            branch = 90

            [modules."manna-discord"]
            line = 60

            [modules."manna-core".packages."*.domain"]
            line = 96
            branch = 91

            [excluded]
            modules = ["manna-testkit", "manna-benchmarks"]
            classes = ["*.Generated*", "*BuildConfig*"]
            """.trimIndent(),
        )

    @Test
    fun `unlisted module gets the default`() {
        assertEquals(Threshold(85, 75), config.threshold("manna-core"))
    }

    @Test
    fun `module section overrides the default key by key`() {
        assertEquals(Threshold(95, 90), config.threshold("manna-engine"))
        assertEquals(Threshold(60, 75), config.threshold("manna-discord"))
    }

    @Test
    fun `package section is separate from the module threshold`() {
        assertEquals(mapOf("*.domain" to Threshold(96, 91)), config.packageThresholds("manna-core"))
        assertEquals(Threshold(85, 75), config.threshold("manna-core"))
        assertEquals(emptyMap<String, Threshold>(), config.packageThresholds("manna-engine"))
    }

    @Test
    fun `exclusions are read as lists`() {
        assertEquals(listOf("manna-testkit", "manna-benchmarks"), config.excludedModules)
        assertEquals(listOf("*.Generated*", "*BuildConfig*"), config.excludedClasses)
    }

    @Test
    fun `typos fail instead of falling back to the default`() {
        val base = "[default]\nline = 85\nbranch = 75\n"
        listOf(
            "[modules.\"a\"]\nlin = 95",
            "[module.\"a\"]\nline = 95",
            "[modules.\"a\"]\nline = high",
            "[modules.\"a\"]\nline = 101",
            "[excluded]\nmodule = [\"a\"]",
        ).forEach { broken ->
            assertThrows(RuntimeException::class.java, { CoverageConfig.parse(base + broken) }, broken)
        }
        assertThrows(IllegalArgumentException::class.java) { CoverageConfig.parse("[default]\nline = 85") }
    }

    @Test
    fun `module without tests and unknown module name are reported`(
        @TempDir root: File,
    ) {
        fun module(
            name: String,
            file: String,
            text: String,
        ) = name to root.resolve(name).also { it.resolve(file).apply { parentFile.mkdirs() }.writeText(text) }

        val problems =
            config.problems(
                mapOf(
                    module("manna-engine", "src/test/kotlin/A.kt", "@Test fun a() = Unit"),
                    module("manna-discord", "src/testDb/java/B.java", "@ParameterizedTest void b() {}"),
                    module("manna-core", "src/main/kotlin/C.kt", "class C"),
                    module("manna-testkit", "src/main/kotlin/D.kt", "class D"),
                    module("manna-api", "build.gradle.kts", ""),
                ),
            )

        assertEquals(2, problems.size, problems.toString())
        assertTrue(problems.any { it.startsWith("manna-core has no tests") })
        assertTrue(problems.any { it.startsWith("manna-benchmarks is listed") })
    }
}
