// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    testImplementation(libs.konsist)
}

// The rules read the sources of every module; without them as inputs a violation would not re-run the cached test.
tasks.test {
    inputs
        .files(rootProject.fileTree(rootDir) { include("manna-*/src/**/*.kt", "manna-*/src/**/*.java") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
