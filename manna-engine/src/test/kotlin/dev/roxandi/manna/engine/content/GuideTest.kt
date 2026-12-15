package dev.roxandi.manna.engine.content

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

private val REFERENCE = Path.of("../guide/reference.md")
private val RECIPES = Path.of("../guide/recipes")
private val BUNDLED = Path.of("../manna-plugin/src/main/resources/content")

/** The public guide stays true: the key reference comes from the schemas, and every recipe compiles. */
class GuideTest {
    @Test
    fun `the key reference matches the schemas`() {
        val expected = reference(MannaContentCompiler(TEST_ENVIRONMENT).jsonSchemas())
        if (System.getProperty("golden.update").toBoolean()) REFERENCE.writeText(expected)

        REFERENCE.readText().replace("\r\n", "\n") shouldBe expected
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
}
