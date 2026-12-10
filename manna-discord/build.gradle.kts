plugins {
    id("manna.kotlin")
    id("manna.test")
}

// Webhooks over java.net.http.HttpClient: no Paper.
dependencies {
    implementation(project(":manna-engine"))

    testImplementation(project(":manna-testkit"))
}
