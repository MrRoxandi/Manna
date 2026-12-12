plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    compileOnly(libs.worldedit)
    testImplementation(libs.worldedit)
    testImplementation(libs.mockk)
}
