plugins {
    id("manna.kotlin")
    id("manna.test")
}

// Pure Kotlin: no Paper, no manna-api.
dependencies {
    api(libs.quill.core)
    api(libs.quill.expr)
    api(libs.quill.actions)

    testImplementation(project(":manna-testkit"))
    testImplementation(libs.kotest.property)
}
