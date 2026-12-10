plugins {
    id("manna.kotlin")
}

// Fakes and builders shared by the tests of the other modules.
dependencies {
    api(project(":manna-api"))
    api(project(":manna-engine"))
    api(libs.quill.testkit)

    compileOnly(libs.paper.api)
}
