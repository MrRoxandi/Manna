// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core

import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.Migrations
import dev.roxandi.manna.engine.content.MannaCompileResult
import dev.roxandi.manna.engine.content.MannaContentCompiler
import dev.roxandi.manna.engine.content.MannaEnvironment
import dev.roxandi.manna.engine.domain.MannaConfig
import java.nio.file.Path
import kotlin.io.path.Path

/** The examples of the repository, compiled the way the engine tests do. */
internal val EXAMPLES: Path = Path("../docs/examples")

internal val EXAMPLES_COMPILED: MannaCompileResult by lazy {
    MannaContentCompiler(
        MannaEnvironment(
            variables =
                mapOf(
                    "MANNA_WEBHOOK_EVENTS" to "https://example.com/events",
                    "MANNA_WEBHOOK_STAFF" to "https://example.com/staff",
                    "HOOK" to "https://example.com/hook",
                ),
            knownWorlds = setOf("world"),
            worldMaxHeight = 320,
        ),
    ).compile(EXAMPLES)
}

/** A migrated SQLite database in [dir]. */
internal fun sqlite(
    dir: Path,
    file: String = "data.db",
): MannaDatabase =
    MannaDatabase.open(MannaConfig.defaults().storage.copy(file = file), dir).also {
        Migrations(it.tables).run(it.database)
    }

/** A logger that keeps every message, so a test can count warnings. */
internal class RecordingLogger : java.util.logging.Logger("manna-test", null) {
    val records = mutableListOf<java.util.logging.LogRecord>()

    init {
        level = java.util.logging.Level.ALL
        useParentHandlers = false
    }

    override fun log(record: java.util.logging.LogRecord) {
        records += record
    }

    fun messages(level: java.util.logging.Level): List<String> = records.filter { it.level == level }.map { it.message }
}
