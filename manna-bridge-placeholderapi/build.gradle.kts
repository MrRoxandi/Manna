plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The bridge to placeholderapi: compiled against its API, loaded by the plugin only when it is enabled (R-BRG-01).
dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    compileOnly(libs.placeholderapi)

    testImplementation(libs.paper.api)
    testImplementation(libs.placeholderapi)
    testImplementation(libs.mockk)
}
