// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("me.champeau.jmh")
}

dependencies {
    jmh(project(":manna-engine"))
    jmh(project(":manna-testkit"))
}

// The results of `./gradlew :manna-benchmarks:jmh`, compared with BASELINE.md (TESTING section 7).
jmh {
    resultFormat = "TEXT"
    humanOutputFile = layout.buildDirectory.file("reports/jmh/human.txt")
}
