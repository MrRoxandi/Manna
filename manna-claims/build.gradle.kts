plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    compileOnly(libs.paper.api)
    testImplementation(libs.paper.api)
}
