// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText

/** The examples as the tests see them: fake webhook addresses and the worlds of the reference server. */
internal val TEST_ENVIRONMENT =
    MannaEnvironment(
        variables =
            mapOf(
                "MANNA_WEBHOOK_EVENTS" to "https://example.com/events",
                "MANNA_WEBHOOK_STAFF" to "https://example.com/staff",
                "HOOK" to "https://example.com/hook",
            ),
        knownWorlds = setOf("world"),
        worldMaxHeight = 320,
    )

internal val EXAMPLES: Path = Path("../docs/examples")

internal fun compileExamples(): MannaCompileResult = MannaContentCompiler(TEST_ENVIRONMENT).compile(EXAMPLES)

/** Writes [text] at [path] under [root], creating the folders. */
internal fun write(
    root: Path,
    path: String,
    text: String,
) {
    root.resolve(path).createParentDirectories().writeText(text.trimIndent() + "\n")
}

// Already indented to the margin, so a test may append another key without breaking the block.
internal val TEST_CONFIG: String =
    """
    config-version: 1
    discord:
      webhooks:
        events: "https://example.com/events"
        staff: "https://example.com/staff"
    """.trimIndent()

/** A drop that is valid unless the case changes one of its keys. */
internal fun writeDrop(
    root: Path,
    body: String = DEFAULT_DROP,
) {
    write(root, "drops/test.yml", body)
}

internal val DEFAULT_DROP: String =
    """
    config-version: 1
    name: Test cargo
    loot:
      rolls: 1
      pools:
        - entries:
            - item: minecraft:dirt
    locations:
      provider: caller
    """.trimIndent()

internal fun compileRoot(root: Path): MannaCompileResult = MannaContentCompiler(TEST_ENVIRONMENT).compile(root)

/** The snapshot of [result], or a failure that shows why the content did not compile. */
internal fun snapshotOf(result: MannaCompileResult): dev.roxandi.manna.engine.domain.MannaSnapshot =
    checkNotNull(result.snapshot) { result.diagnostics.joinToString("\n") }
