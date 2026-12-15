// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.schedule.ScheduleScope
import dev.roxandi.quill.actions.EventDef
import dev.roxandi.quill.actions.MechanicDef
import dev.roxandi.quill.actions.TargeterDef
import dev.roxandi.quill.core.value.ValueType
import dev.roxandi.quill.expr.ExprScope
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyToRecursively
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText

private val REFERENCE = Path.of("../wiki/Reference-Keys.md")
private val ACTIONS = Path.of("../wiki/Reference-Actions.md")
private val RECIPES = Path.of("../examples/recipes")
private val RECIPES_PAGE = Path.of("../wiki/Recipes.md")
private val BUNDLED = Path.of("../manna-plugin/src/main/resources/content")

/** The public wiki stays true: the key reference comes from the schemas, and every recipe compiles. */
class GuideTest {
    @Test
    fun `the key reference matches the schemas`() {
        matches(REFERENCE, reference(MannaContentCompiler(TEST_ENVIRONMENT).jsonSchemas()))
    }

    @Test
    fun `the action reference matches the registry and the scopes`() {
        matches(ACTIONS, actions())
    }

    private fun matches(
        page: Path,
        expected: String,
    ) {
        if (System.getProperty("golden.update").toBoolean()) page.writeText(expected)

        page.readText().replace("\r\n", "\n") shouldBe expected
    }

    @Test
    fun `the recipes page shows every recipe file`() {
        val page = RECIPES_PAGE.readText().replace("\r\n", "\n")
        val files =
            RECIPES
                .toFile()
                .walkTopDown()
                .filter { it.extension == "yml" }
                .toList()
        files.size shouldBe 5
        files.forEach { page.contains(it.readText().trimEnd()) shouldBe true }
    }

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun `every recipe compiles over the bundled content`(
        @TempDir root: Path,
    ) {
        val recipes = RECIPES.listDirectoryEntries().filter { it.toFile().isDirectory }
        recipes.size shouldBe 4
        recipes.forEach { recipe ->
            val target = root.resolve(recipe.fileName.toString())
            BUNDLED.copyToRecursively(target, followLinks = false, overwrite = true)
            recipe.copyToRecursively(target, followLinks = false, overwrite = true)

            compileRoot(target).diagnostics.shouldBeEmpty()
        }
    }

    private fun reference(schemas: Map<String, String>): String =
        buildString {
            append("# Configuration keys\n\n")
            append("Generated from the schemas of the plugin. Do not edit by hand: run\n")
            append("`./gradlew :manna-engine:test -Pgolden.update=true`.\n")
            val load = Load(LoadSettings.builder().build())
            schemas.toSortedMap().forEach { (category, text) ->
                val schema = load.loadFromString(text) as Map<*, *>
                appendLine().appendLine("## $category").appendLine()
                appendLine("| Key | Values | Default |").appendLine("| --- | --- | --- |")
                rows(schema, schema["\$defs"] as Map<*, *>, "", emptySet())
            }
        }

    private fun StringBuilder.rows(
        node: Map<*, *>,
        definitions: Map<*, *>,
        path: String,
        seen: Set<String>,
    ) {
        val keys = (node["properties"] as? Map<*, *>).orEmpty()
        keys.forEach { (name, value) ->
            val child = value as Map<*, *>
            val key = if (path.isEmpty()) "$name" else "$path.$name"
            val default = child["default"]?.let { "`$it`" }.orEmpty()
            append("| `$key` | ${describe(child).joinToString(" or ")} | $default |\n")
            nested(child, definitions, key, seen)
        }
    }

    // Sections, list items and the alternatives of a value all hold further keys.
    private fun StringBuilder.nested(
        node: Map<*, *>,
        definitions: Map<*, *>,
        path: String,
        seen: Set<String>,
    ) {
        val reference = (node["\$ref"] as? String)?.substringAfterLast('/')
        if (reference != null && reference != "inherited" && reference !in seen) {
            nested(definitions[reference] as Map<*, *>, definitions, path, seen + reference)
        }
        rows(node, definitions, path, seen)
        (node["anyOf"] as? List<*>)?.forEach { nested(it as Map<*, *>, definitions, path, seen) }
        (node["items"] as? Map<*, *>)?.let { nested(it, definitions, "$path[]", seen) }
    }

    // The words for the values of one key; the `inherited` alternative is how templates work, not a value.
    private fun describe(node: Map<*, *>): List<String> {
        val values = node["enum"] as? List<*>
        val options = node["anyOf"] as? List<*>
        return when {
            values != null -> listOf(values.joinToString { "`$it`" })
            options != null -> options.flatMap { describe(it as Map<*, *>) }.distinct()
            else -> listOfNotNull(word(node)?.replace("|", "\\|"))
        }
    }

    private fun word(node: Map<*, *>): String? {
        val reference = (node["\$ref"] as? String)?.substringAfterLast('/')
        return when {
            reference == "inherited" || node["type"] == "null" -> null
            reference != null || node["type"] == "object" -> "section"
            node["type"] == "array" -> "list"
            else -> (node["description"] as? String)?.removeSuffix(".") ?: "${node["type"]}"
        }
    }

    private fun actions(): String =
        buildString {
            appendLine("# Actions and expressions").appendLine()
            appendLine("Generated from the plugin. Do not edit by hand: run")
            appendLine("`./gradlew :manna-engine:test -Pgolden.update=true`. Addons may add more words.")
            val registry = MannaActions.registry()
            table("Mechanics", "Mechanic", "Arguments")
            entries(registry, "mechanics").forEach { (name, it) -> row(name, arguments((it as MechanicDef).args)) }
            table("Targeters", "Targeter", "Arguments")
            entries(registry, "targeters").forEach { (name, it) -> row("@$name", arguments((it as TargeterDef).args)) }
            table("Events", "Event", "Arguments", "Variables")
            entries(registry, "events").forEach { (name, it) ->
                val event = it as EventDef
                row(name, arguments(event.args), event.provides.keys.joinToString { key -> "`$key`" })
            }
            val scopes =
                linkedMapOf(
                    "schedule" to ScheduleScope.always(),
                    "spawn" to ScheduleScope.spawn(),
                    "drop" to ScheduleScope.drop(),
                    "action line" to MannaActions.scope(),
                )
            words("Functions", "Function", scopes, "functions")
            words("Variables", "Variable", scopes, "variables")
        }

    // One row per word of the scopes, with every context that declares it.
    private fun StringBuilder.words(
        title: String,
        column: String,
        scopes: Map<String, ExprScope>,
        field: String,
    ) {
        val found = sortedMapOf<String, MutableList<String>>()
        scopes.forEach { (context, scope) ->
            entries(scope, field).forEach { (name, info) ->
                found.getOrPut(signature(name, info)) { mutableListOf() } += context
            }
        }
        table(title, column, "Available in")
        found.forEach { (word, contexts) -> row(word, contexts.joinToString()) }
    }

    private fun signature(
        name: String,
        info: Any,
    ): String {
        val function = info.javaClass.declaredFields.any { it.name == "returns" }
        return if (function) {
            val args = (field(info, "args") as List<*>).joinToString { it.toString().lowercase() }
            "$name($args): ${field(info, "returns").toString().lowercase()}"
        } else {
            val fields = (field(info, "fields") as Map<*, *>?).orEmpty().keys
            if (fields.isEmpty()) name else "$name.{${fields.joinToString()}}"
        }
    }

    // Quill keeps the registered words private; reading them here fails loudly if an upgrade renames a field.
    private fun field(
        owner: Any,
        name: String,
    ): Any? =
        owner.javaClass
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(owner)

    private fun entries(
        owner: Any,
        name: String,
    ): List<Pair<String, Any>> = (field(owner, name) as Map<*, *>).map { (key, value) -> "$key" to value as Any }

    private fun arguments(args: Map<String, ValueType<*>>): String =
        args.entries.joinToString { (name, type) -> "`$name` (${type.name})" }

    private fun StringBuilder.table(
        title: String,
        vararg columns: String,
    ) {
        appendLine().appendLine("## $title").appendLine()
        appendLine(columns.joinToString(" | ", "| ", " |"))
        appendLine(columns.joinToString(" | ", "| ", " |") { "---" })
    }

    private fun StringBuilder.row(
        word: String,
        vararg cells: String,
    ) {
        appendLine((listOf("`$word`") + cells).joinToString(" | ", "| ", " |"))
    }
}
