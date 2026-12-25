plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "io.github.buwe.trashure"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.buwe.trashure"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        lintConfig = file("lint.xml")
        warningsAsErrors = true
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    testImplementation(libs.junit)
}

// Guard tests scan every shipped source set, so they must rerun whenever those change,
// even if the compiled classes stay the same (e.g. manifest or resource edits).
tasks.withType<Test>().configureEach {
    inputs
        .files(fileTree("src") { exclude("test/**", "androidTest/**") })
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

ktlint {
    version.set(libs.versions.ktlint)
}

detekt {
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
}

kover {
    reports {
        filters {
            excludes {
                classes("*.BuildConfig", "*.R", "*.R$*", "*.ComposableSingletons*")
                annotatedBy("androidx.compose.ui.tooling.preview.Preview")
            }
        }
        verify {
            rule {
                bound {
                    minValue.set(100)
                    coverageUnits.set(kotlinx.kover.gradle.plugin.dsl.CoverageUnit.LINE)
                }
                bound {
                    minValue.set(100)
                    coverageUnits.set(kotlinx.kover.gradle.plugin.dsl.CoverageUnit.BRANCH)
                }
            }
        }
    }
}
