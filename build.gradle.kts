plugins {
    id("manna.coverage")
    alias(libs.plugins.jmh) apply false
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.runPaper) apply false
}

allprojects {
    group = "dev.roxandi.manna"
    version = providers.gradleProperty("mannaVersion").get()
}
