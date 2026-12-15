// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoObjectDeclaration
import com.lemonappdev.konsist.api.declaration.KoPropertyDeclaration
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Architecture rules 1-13 of the test plan: boundaries between modules, Paper, time, randomness, scheduling, the
 * public API and the parity of the DSL vocabulary and diagnostic codes with `docs/DSL.md`.
 */
class ArchitectureTest {
    @Test
    @Tag("R-ARCH-01")
    fun `engine and discord import no server classes`() {
        val violations =
            mainFiles("manna-engine", "manna-discord").flatMap { file ->
                file.imports
                    .filter { import -> SERVER_PACKAGES.any { import.name.startsWith(it) } }
                    .map { "${file.path}: ${it.name}" }
            }
        withClue(rule(1, "no org.bukkit, io.papermc, net.kyori or com.destroystokyo in engine and discord")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-02")
    fun `no module imports the YAML parser or the expression engine directly`() {
        val violations =
            mainFiles().flatMap { file ->
                file.imports
                    .filter { import -> QUILL_ONLY_PACKAGES.any { import.name.startsWith(it) } }
                    .map { "${file.path}: ${it.name}" }
            }
        withClue(rule(2, "org.snakeyaml.engine and org.apache.commons.jexl3 come only through Quill")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-03")
    fun `third-party plugin APIs stay in bridges and bridges stay independent`() {
        val foreignApis =
            mainFiles().filterNot { it.isBridge() }.flatMap { file ->
                file.imports
                    .filter { import -> PLUGIN_API_PACKAGES.any { import.name.startsWith(it) } }
                    .map { "${file.path}: ${it.name}" }
            }
        val bridgeCoupling =
            mainFiles().filter { it.isBridge() }.flatMap { file ->
                file.imports
                    .map { it.name }
                    .filter { import -> import.forbiddenInBridge(file) }
                    .map { "${file.path}: $it" }
            }
        withClue(rule(3, "plugin APIs live only in bridges; a bridge imports neither core nor another bridge")) {
            (foreignApis + bridgeCoupling).shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-04")
    fun `no CraftBukkit or NMS imports`() {
        val violations =
            mainFiles().flatMap { file ->
                file.imports
                    .filter { import -> NMS_PACKAGES.any { import.name.startsWith(it) } }
                    .map { "${file.path}: ${it.name}" }
            }
        withClue(rule(4, "no module imports org.bukkit.craftbukkit or net.minecraft")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-05")
    fun `wall-clock reads happen only in Clock implementations`() {
        val violations =
            mainFiles().flatMap { file ->
                val calls = WALL_CLOCK_CALLS.filter { file.hasCode(it) }
                val clockCalls = if (file.declaresClock()) emptyList() else calls
                val nanoCalls =
                    if (file.allowsNanoTime()) {
                        emptyList()
                    } else {
                        listOfNotNull(NANO_TIME.takeIf { file.hasCode(it) })
                    }
                (clockCalls + nanoCalls).map { "${file.path}: $it" }
            }
        withClue(rule(5, "wall clock only in Clock; System.nanoTime only in TickBudget and benchmarks")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-06")
    fun `randomness comes only from RandomSource implementations`() {
        val violations =
            mainFiles().flatMap { file ->
                if (file.declaresRandomSource()) {
                    emptyList()
                } else {
                    RANDOM_CALLS.filter { file.hasCode(it) }.map { "${file.path}: $it" }
                }
            }
        withClue(rule(6, "randomness only in RandomSource implementations")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-07")
    fun `scheduling goes through the single MCCoroutine adapter`() {
        val violations =
            mainFiles().flatMap { file ->
                val adapter = file.name.removeSuffix(".kt") == "MannaScheduler"
                val forbidden = if (adapter) emptyList() else SCHEDULER_CALLS + FOLIA_CALLS
                val coroutines =
                    file.imports
                        .filter {
                            it.name.startsWith("kotlinx.coroutines") ||
                                it.name.startsWith("com.github.shynixn.mccoroutine")
                        }.filterNot { adapter }
                        .map { it.name }
                val scopes =
                    if (adapter) {
                        emptyList()
                    } else {
                        listOf("GlobalScope", "CoroutineScope(").filter { file.hasCode(it) }
                    }
                (forbidden.filter { file.hasCode(it) } + coroutines + scopes).map { "${file.path}: $it" }
            }
        withClue(rule(7, "scheduler calls and coroutine scopes belong to the MannaScheduler adapter")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-08")
    fun `HTTP client lives only in manna-discord`() {
        val violations =
            mainFiles().filterNot { it.moduleName == "manna-discord" }.flatMap { file ->
                file.imports
                    .filter { it.name.startsWith(HTTP_PACKAGE) }
                    .map { "${file.path}: ${it.name}" }
            }
        withClue(rule(8, "java.net.http is imported only by manna-discord")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-11")
    fun `public manna-api declarations have KDoc`() {
        val violations =
            mainFiles("manna-api")
                .flatMap { file -> file.classesAndInterfacesAndObjects(includeNested = true) }
                .filter { it.hasPublicOrDefaultModifier }
                .filterNot { it.hasKDoc || it.name.endsWith("BuildConfig") }
                .map { "${it.path}: ${it.name}" }
        withClue(rule(11, "every public manna-api class, interface and object has KDoc")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-12")
    fun `no mutable global state outside the plugin entry point`() {
        // shortcut: only var is visible to Konsist; a val holding a mutable collection is not detected.
        val violations =
            mainFiles().flatMap { file ->
                file
                    .properties(includeNested = true)
                    .filter { it.isVar }
                    .filter { it.isTopLevel || it.containingDeclaration is KoObjectDeclaration }
                    .filterNot { it.livesInPluginEntryPoint() }
                    .map { "${it.path}: var ${it.name}" }
            }
        withClue(rule(12, "no top-level var and no var in an object, except the plugin entry point")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-13")
    fun `domain classes import no runtime`() {
        val violations =
            mainFiles().flatMap { file ->
                if (DOMAIN_PACKAGE.containsMatchIn(file.packagee?.name.orEmpty())) {
                    file.imports.filter { RUNTIME_PACKAGE.containsMatchIn(it.name) }.map { "${file.path}: ${it.name}" }
                } else {
                    emptyList()
                }
            }
        withClue(rule(13, "a class in a domain package imports nothing from a runtime package")) {
            violations.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-09")
    fun `every DSL word registered in code is described in the document`() {
        val registered =
            mapOf(
                "mechanics" to registeredNames("MechanicDef"),
                "events" to registeredNames("EventDef"),
                "targeters" to registeredNames("TargeterDef"),
                "functions" to registeredExpressionNames(),
            )
        val document =
            mapOf(
                "mechanics" to docNames(dslSection("## 13.", "## 14."), NAME),
                "events" to docNames(dslSection("## 11.", "## 12."), NAME),
                "targeters" to docNames(dslSection("## 14.", "## 15."), TARGETER),
                "functions" to docNames(dslSection("## 10.", "## 11."), NAME),
            )
        // The parser really sees the tables it compares with, so an empty set means "nothing registered".
        document.getValue("mechanics") shouldContain "message"
        document.getValue("events") shouldContain "land"
        document.getValue("targeters") shouldContain "here"
        document.getValue("functions") shouldContain "online"
        val missing =
            registered.flatMap { (kind, names) ->
                names.filterNot { it in document.getValue(kind) }.map { "$kind: $it" }
            }
        withClue(rule(9, "every mechanic, event, targeter and expression function is in docs/DSL.md")) {
            missing.shouldBeEmpty()
        }
    }

    @Test
    @Tag("R-ARCH-10")
    fun `the MN codes of code and document are the same`() {
        val document = CODE.findAll(dslSection("## 18.", null)).map { it.value }.toSet()
        val code =
            mainFiles().flatMap { file -> CODE.findAll(file.text).map { it.value }.toList() }.toSet()
        withClue(rule(10, "every MN code of code is in DSL section 18, and the other way round")) {
            (code - document).shouldBeEmpty()
            (document - code).shouldBeEmpty()
        }
    }

    private fun rule(
        number: Int,
        text: String,
    ) = "R-ARCH-${number.toString().padStart(2, '0')}: $text"

    /** Production sources of every Manna module; the architecture tests themselves are meta code. */
    private fun mainFiles(vararg modules: String): List<KoFileDeclaration> {
        val selected = modules.toSet()
        return scope
            .files
            .filter { it.moduleName.startsWith("manna-") && it.moduleName != "manna-architecture-tests" }
            .filter { selected.isEmpty() || it.moduleName in selected }
            .filter { it.path.replace('\\', '/').contains("/src/main/") }
    }

    private fun KoFileDeclaration.isBridge() = moduleName.startsWith("manna-bridge-")

    private fun String.forbiddenInBridge(file: KoFileDeclaration): Boolean {
        val ownBridge = "dev.roxandi.manna.bridge." + file.moduleName.removePrefix("manna-bridge-").replace('-', '.')
        val importsCore = startsWith("dev.roxandi.manna.core.")
        val importsOtherBridge = startsWith("dev.roxandi.manna.bridge.") && !startsWith(ownBridge)
        return importsCore || importsOtherBridge
    }

    private fun KoFileDeclaration.declaresClock() = declaresType("Clock")

    private fun KoFileDeclaration.declaresRandomSource() = declaresType("RandomSource")

    private fun KoFileDeclaration.declaresType(name: String): Boolean =
        classes().any { it.name.endsWith(name) || it.hasParentWithName(name) }

    private fun KoFileDeclaration.allowsNanoTime() = moduleName == "manna-benchmarks" || name.contains("TickBudget")

    private fun KoPropertyDeclaration.livesInPluginEntryPoint(): Boolean =
        containingFile.classes().any { it.hasParentWithName("JavaPlugin") }

    /** Text without comments, so a mention in KDoc does not count as a call. */
    private fun KoFileDeclaration.hasCode(text: String) = code().contains(text)

    private fun KoFileDeclaration.code() = text.replace(COMMENTS, "")

    /** The part of `docs/DSL.md` from [from] to [to], or to the end of the file. */
    private fun dslSection(
        from: String,
        to: String?,
    ): String {
        val file = Path.of("../docs/DSL.md")
        // The DSL document is kept out of the public repository, so the parity rules run only where it exists.
        assumeTrue(Files.isRegularFile(file)) { "docs/DSL.md is absent; the DSL parity rules are skipped" }
        val text = Files.readString(file)
        val start = text.indexOf(from).also { check(it >= 0) { "docs/DSL.md has no \"$from\"" } }
        val end =
            to?.let { marker ->
                text.indexOf(marker).also { check(it >= 0) { "docs/DSL.md has no \"$marker\"" } }
            }
        return text.substring(start, end ?: text.length)
    }

    /** The first word of every backticked token of [section] that [pattern] accepts. */
    private fun docNames(
        section: String,
        pattern: Regex,
    ): Set<String> =
        BACKTICK
            .findAll(section)
            .mapNotNull { token -> pattern.find(token.groupValues[1])?.groupValues?.getOrNull(1) }
            .toSet()

    /** The names your code passes to a constructor such as `MechanicDef`, by position or by `name =`. */
    private fun registeredNames(marker: String): Set<String> =
        mainFiles("manna-engine", "manna-core")
            .flatMap { file ->
                listOf(
                    Regex("""$marker\([^)]*?name\s*=\s*"([^"]+)""""),
                    Regex("""$marker\(\s*"([^"]+)""""),
                ).flatMap { pattern -> pattern.findAll(file.text).map { it.groupValues[1] }.toList() }
            }.toSet()

    /** The names your code passes to `ExprScope.variable`, `objectVariable` and `function`. */
    private fun registeredExpressionNames(): Set<String> =
        mainFiles("manna-engine", "manna-core")
            .flatMap { file -> EXPRESSION.findAll(file.text).map { it.groupValues[1] }.toList() }
            .toSet()

    private companion object {
        val scope = Konsist.scopeFromProject()

        val SERVER_PACKAGES = listOf("org.bukkit", "io.papermc", "net.kyori", "com.destroystokyo")
        val QUILL_ONLY_PACKAGES = listOf("org.snakeyaml.engine", "org.apache.commons.jexl3")
        val NMS_PACKAGES = listOf("org.bukkit.craftbukkit", "net.minecraft")
        const val HTTP_PACKAGE = "java.net.http"

        // Packages of the third-party plugin APIs integrated through bridges; add each new bridge here.
        val PLUGIN_API_PACKAGES =
            listOf(
                "com.sk89q", // WorldGuard and WorldEdit
                "me.clip.placeholderapi",
                "io.github.miniplaceholders",
                "net.momirealms", // CraftEngine
                "kr.toxicity.model", // BetterModel
                "dev.rosewood.roseloot",
                "io.lumine", // MythicMobs
                "de.bluecolored.bluemap",
                "xyz.jpenilla.squaremap",
                "org.dynmap",
                "net.pl3x.map",
                "me.ryanhamshire.GriefPrevention",
                "com.palmergames.bukkit", // Towny
                "me.angeschossen.lands",
                "net.william278.huskclaims",
                "com.nexomc.nexo",
                "dev.lone.itemsadder",
                "net.milkbowl.vault",
            )

        val WALL_CLOCK_CALLS = listOf("System.currentTimeMillis", "Instant.now", "LocalDateTime.now")
        const val NANO_TIME = "System.nanoTime"
        val RANDOM_CALLS =
            listOf("java.util.Random", "kotlin.random.Random.Default", "Math.random", "ThreadLocalRandom")
        val SCHEDULER_CALLS = listOf("Bukkit.getScheduler", "BukkitRunnable")
        val FOLIA_CALLS = listOf(".regionScheduler", ".globalRegionScheduler", ".asyncScheduler", ".scheduler.execute(")

        val DOMAIN_PACKAGE = Regex("""(^|\.)domain(\.|$)""")
        val RUNTIME_PACKAGE = Regex("""(^|\.)runtime(\.|$)""")
        val COMMENTS = Regex("""(?s)/\*.*?\*/|//[^\n]*""")

        val BACKTICK = Regex("""`([^`]+)`""")
        val NAME = Regex("""^([a-z_][a-z0-9_]*)""")
        val TARGETER = Regex("""^@([a-z_]+)$""")
        val EXPRESSION = Regex("""\.(?:variable|objectVariable|function)\(\s*"([^"]+)"""")
        val CODE = Regex("""MN-[A-Z]+-\d{3}""")
    }
}
