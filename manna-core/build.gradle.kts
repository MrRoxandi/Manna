// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    implementation(project(":manna-claims"))
    implementation(project(":manna-engine"))
    implementation(project(":manna-discord"))
    implementation(libs.cloud.paper)

    compileOnly(libs.paper.api)
    // MCCoroutine and coroutines are supplied by the plugin loader at runtime, never shaded into manna-core.
    compileOnly(libs.mccoroutine.folia.api)
    compileOnly(libs.kotlinx.coroutines.core)
    compileOnly(libs.exposed.core)
    compileOnly(libs.exposed.jdbc)
    compileOnly(libs.hikaricp)
    compileOnly(libs.sqlite.jdbc)
    compileOnly(libs.mariadb)
    compileOnly(libs.postgresql)

    testImplementation(project(":manna-testkit"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.mockk)
    testImplementation(libs.mccoroutine.folia.api)
    testImplementation(libs.mccoroutine.folia.core)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotest.property)
    testImplementation(libs.exposed.core)
    testImplementation(libs.exposed.jdbc)
    testImplementation(libs.hikaricp)
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.mariadb)
    testImplementation(libs.postgresql)
}
