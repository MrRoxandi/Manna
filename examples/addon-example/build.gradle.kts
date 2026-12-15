plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    // An addon outside this repository uses com.github.MrRoxandi.Manna:manna-api instead (see README.md).
    compileOnly(project(":manna-api"))
    compileOnly(libs.paper.api)

    testImplementation(project(":manna-api"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
