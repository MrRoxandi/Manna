// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    implementation(project(":manna-claims"))
    compileOnly(libs.paper.api)
    compileOnly(libs.towny) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.towny) { isTransitive = false }
    testImplementation(libs.mockk)
}
