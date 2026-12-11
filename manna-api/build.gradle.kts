plugins {
    id("manna.kotlin")
    id("manna.test")
}

// The public API of addons and bridges.
kotlin {
    explicitApi()
}

dependencies {
    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
