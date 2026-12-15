// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// Fakes and builders shared by the tests of the other modules.
dependencies {
    api(project(":manna-api"))
    api(project(":manna-engine"))
    api(libs.quill.testkit)

    compileOnly(libs.paper.api)
}

// docs/examples is the source of truth; the testkit ships a copy for consumers outside the repository.
val syncExamples =
    tasks.register("syncExamples") {
        group = "verification"
        description =
            "Checks that the bundled docs/examples copies match the source, or rewrites them with -PupdateExamples."

        val source = rootProject.file("docs/examples")
        val copy = file("src/main/resources/examples")
        val update = providers.gradleProperty("updateExamples").isPresent

        doLast {
            if (update) {
                copy.deleteRecursively()
                source.copyRecursively(copy)
                return@doLast
            }

            fun files(root: File): Map<String, File> =
                root
                    .walkTopDown()
                    .filter { it.isFile }
                    .associateBy { it.relativeTo(root).invariantSeparatorsPath }

            val expected = files(source)
            val actual = files(copy)
            val missing = expected.keys - actual.keys
            val extra = actual.keys - expected.keys
            val changed =
                (expected.keys intersect actual.keys)
                    .filter { !expected.getValue(it).readBytes().contentEquals(actual.getValue(it).readBytes()) }
            if (missing.isNotEmpty() || extra.isNotEmpty() || changed.isNotEmpty()) {
                error(
                    "src/main/resources/examples is out of date with docs/examples " +
                        "(missing: $missing, extra: $extra, changed: $changed). " +
                        "Run ./gradlew :manna-testkit:syncExamples -PupdateExamples.",
                )
            }
        }
    }

tasks.named("check") {
    dependsOn(syncExamples)
}
