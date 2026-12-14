plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    compileOnly(project(":manna-api"))
    compileOnly(libs.paper.api)

    testImplementation(project(":manna-api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
