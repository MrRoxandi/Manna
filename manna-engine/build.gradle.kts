// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// Pure Kotlin: no Paper, no manna-api.
dependencies {
    // Test only: reads the exported JSON schemas for the public key reference; Quill brings it at runtime.
    testImplementation("org.snakeyaml:snakeyaml-engine:3.2")
    api(libs.quill.core)
    api(libs.quill.expr)
    api(libs.quill.actions)

    testImplementation(project(":manna-testkit"))
    testImplementation(libs.kotest.property)
}
