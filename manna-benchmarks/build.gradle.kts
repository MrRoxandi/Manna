plugins {
    id("manna.kotlin")
    id("me.champeau.jmh")
}

dependencies {
    jmh(project(":manna-engine"))
    jmh(project(":manna-testkit"))
}
