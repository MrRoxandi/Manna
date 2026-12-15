// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.testkit.GoldenFile
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class ExamplesContentTest {
    @Test
    @Tag("R-CFG-10")
    @Tag("R-CFG-11")
    fun `the reference content compiles without errors or warnings`() {
        val result = compileExamples()

        result.diagnostics.shouldBeEmpty()
        result.snapshot shouldNotBe null
        result.hasErrors() shouldBe false
    }

    @Test
    @Tag("R-CFG-10")
    fun `the compiled examples match the golden normalized json`() {
        val snapshot = checkNotNull(compileExamples().snapshot)

        GoldenFile.assertMatches("examples.json", MannaJson.document(snapshot))
    }

    @Test
    @Tag("R-SCM-04")
    fun `every category exports a json schema`() {
        val schemas = MannaContentCompiler(TEST_ENVIRONMENT).jsonSchemas()

        schemas.keys shouldBe MannaSchemas.create().names
        schemas.values.forEach { it shouldNotBe "" }
        schemas.forEach { (category, text) -> GoldenFile.assertMatches("schema/$category.json", text) }
    }

    @Test
    @Tag("R-DROP-09")
    fun `a second compilation gives an equal snapshot and leaves the first one untouched`() {
        val first = checkNotNull(compileExamples().snapshot)
        val second = checkNotNull(compileExamples().snapshot)

        first shouldBe second
        first.drops.getValue("legendary").name shouldBe "<gold>Legendary cargo"
    }
}
