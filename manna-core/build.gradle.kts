plugins {
    id("manna.kotlin")
    id("manna.test")
}

dependencies {
    implementation(project(":manna-api"))
    implementation(project(":manna-engine"))
    implementation(project(":manna-discord"))
    implementation(libs.cloud.paper)

    compileOnly(libs.paper.api)
    // Loaded at runtime by the Paper library loader, not shaded.
    compileOnly(libs.sqlite.jdbc)
    compileOnly(libs.hikaricp)

    testImplementation(project(":manna-testkit"))
    testImplementation(libs.mockbukkit)
    testImplementation(libs.mockk)
    testImplementation(libs.sqlite.jdbc)
    testImplementation(libs.hikaricp)
}
