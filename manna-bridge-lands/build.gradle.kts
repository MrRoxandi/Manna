plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    implementation(project(":manna-claims"))
    compileOnly(libs.paper.api)
    compileOnly(libs.lands) { isTransitive = false }

    testImplementation(libs.paper.api)
    testImplementation(libs.lands) { isTransitive = false }
    testImplementation(libs.mockk)
}
