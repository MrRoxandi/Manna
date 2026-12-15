// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.bootstrap

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

class BundledContentTest {
    @TempDir
    lateinit var dir: Path

    private fun bundle(root: Path) {
        root.resolve("content/drops").createDirectories()
        root.resolve("content/config.yml").writeText("bundled config")
        root.resolve("content/drops/common.yml").writeText("bundled common")
    }

    @Test
    fun `the first start copies every file and a later one keeps the edits`() {
        val code = dir.resolve("classes").also(::bundle)
        val data = dir.resolve("data")

        BundledContent.copy(code, data).size shouldBe 2
        data.resolve("drops/common.yml").readText() shouldBe "bundled common"

        data.resolve("config.yml").writeText("edited")
        BundledContent.copy(code, data).shouldBeEmpty()
        data.resolve("config.yml").readText() shouldBe "edited"

        // A folder with its own config.yml is not a first start: a missing file stays missing.
        data.resolve("drops/common.yml").toFile().delete()
        BundledContent.copy(code, data).shouldBeEmpty()
    }

    @Test
    fun `the content is read from a jar too, and nothing is copied without it`() {
        val jar = dir.resolve("plugin.jar")
        FileSystems
            .newFileSystem(
                URI.create("jar:${jar.toUri()}"),
                mapOf("create" to "true"),
            ).use { bundle(it.getPath("/")) }

        BundledContent.copy(jar, dir.resolve("data")).size shouldBe 2
        BundledContent.copy(null, dir.resolve("other")).shouldBeEmpty()
        BundledContent.copy(dir.resolve("missing.jar"), dir.resolve("other")).shouldBeEmpty()
        BundledContent.copy(dir.resolve("data"), dir.resolve("other")).shouldBeEmpty()
    }
}
