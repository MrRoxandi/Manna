// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("manna.coverage")
    alias(libs.plugins.jmh) apply false
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.runPaper) apply false
    alias(libs.plugins.minotaur) apply false
    alias(libs.plugins.hangarPublish) apply false
}

allprojects {
    group = "dev.roxandi.manna"
    version = providers.gradleProperty("mannaVersion").get()
}
