// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.kotlin")
    id("manna.test")
}

// Webhooks over java.net.http.HttpClient: no Paper.
dependencies {
    implementation(project(":manna-engine"))

    testImplementation(project(":manna-testkit"))
}
