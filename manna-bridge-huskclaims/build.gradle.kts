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
    compileOnly(libs.huskclaims.bukkit) { isTransitive = false }
    compileOnly(libs.huskclaims.common) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.huskclaims.bukkit) { isTransitive = false }
    testImplementation(libs.huskclaims.common) { isTransitive = false }
    testImplementation(libs.mockk)
}
