// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.bootstrap

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.relativeTo
import kotlin.streams.asSequence

/**
 * Copies the content bundled in the plugin jar, `content/`, into the data folder on the first start (ARCHITECTURE
 * section 3): a folder that already has a `config.yml` is the server's own content and is left alone, and a file
 * that already exists is never overwritten.
 */
internal object BundledContent {
    private const val ROOT = "content"
    private const val CONFIG = "config.yml"

    /** Copies from [code], the jar or the class folder of the plugin, into [target]; returns the files copied. */
    fun copy(
        code: Path?,
        target: Path,
    ): List<Path> =
        when {
            code == null || !code.exists() || target.resolve(CONFIG).exists() -> emptyList()
            code.isDirectory() -> copyTree(code.resolve(ROOT), target)
            else -> FileSystems.newFileSystem(code).use { jar -> copyTree(jar.getPath(ROOT), target) }
        }

    private fun copyTree(
        root: Path,
        target: Path,
    ): List<Path> {
        if (!root.isDirectory()) return emptyList()
        return Files.walk(root).use { files ->
            files
                .asSequence()
                .filter { it.isRegularFile() }
                .mapNotNull { file ->
                    val into = target.resolve(file.relativeTo(root).toString())
                    if (into.exists()) return@mapNotNull null
                    into.parent.createDirectories()
                    file.copyTo(into)
                    into
                }.toList()
        }
    }
}
