// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin.tools

import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.system.exitProcess

/**
 * Compiles the content roots given as arguments for `validateContent`: the bundled content and `docs/examples`.
 * A root that does not exist is skipped; any diagnostic at all fails the build, so the examples stay warning-free.
 */
public fun main(args: Array<String>) {
    var failed = false
    for (root in args.map { Path.of(it) }) {
        if (!root.isDirectory()) {
            println("$root: not a directory, skipped")
            continue
        }
        val result = MannaContentCompiler(MannaEnvironment()).compile(root)
        val snapshot = result.snapshot
        if (snapshot == null) {
            failed = true
            println("$root: ${result.diagnostics.size} diagnostics, no content")
        } else {
            println(
                "$root: ${snapshot.drops.size} drops, ${snapshot.loot.size} loot tables, " +
                    "${snapshot.schedules.size} schedules",
            )
            if (result.diagnostics.isNotEmpty()) failed = true
        }
        result.diagnostics.forEach { diagnostic ->
            val hint = diagnostic.hint?.let { " ($it)" }.orEmpty()
            println("  ${diagnostic.pos}: ${diagnostic.severity} ${diagnostic.code.id}: ${diagnostic.message}$hint")
        }
    }
    if (failed) exitProcess(1)
}
