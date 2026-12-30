plugins {
    `kotlin-dsl`
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
}

dependencies {
    testImplementation(libs.junit)
}

ktlint {
    version.set(libs.versions.ktlint)
}

detekt {
    config.setFrom(file("../config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
}

// The app's pure geometry and the place lists' writer, shared with the generator: owned and linted by the app,
// only compiled here.
kotlin {
    sourceSets.main {
        kotlin.srcDir("../app/src/geometry/kotlin")
        kotlin.srcDir("../app/src/placeLists/kotlin")
    }
}

// Their only package: buildSrc's own code lies in the default package.
val sharedFiles = "io/github/buwe/trashure/places/**"

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    exclude(sharedFiles)
}

ktlint {
    filter {
        exclude(sharedFiles)
    }
}
