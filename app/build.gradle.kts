plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
    alias(libs.plugins.ktlint)
}

// Pure geometry shared with the place generator in buildSrc, which compiles the folder as well.
val geometrySources = "src/geometry/kotlin"

// The place lists' writer: the generator's in buildSrc, here only for the unit tests to write their lists with.
val placeListSources = "src/placeLists/kotlin"

android {
    namespace = "io.github.buwe.trashure"
    // Compose 1.13 (BOM 2026.12) requires API 37.1 to compile against.
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 1
            }
    }

    defaultConfig {
        applicationId = "io.github.buwe.trashure"
        minSdk = 34
        targetSdk = 37
        versionCode = 22
        versionName = "0.0.20"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Interim: Uwe's device check runs on a release build signed with the debug key.
            // Replace with a real release key before the app is distributed.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets
        .getByName("main")
        .kotlin.directories
        .add(geometrySources)
    sourceSets
        .getByName("test")
        .kotlin.directories
        .add(placeListSources)

    lint {
        lintConfig = file("lint.xml")
        warningsAsErrors = true
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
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

// ktlint takes an Android source set's folders when the set is created, before the shared ones above are added.
mapOf("MainSourceSet" to geometrySources, "TestSourceSet" to placeListSources).forEach { (set, folder) ->
    tasks.withType<org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask>().configureEach {
        if (name.endsWith("Over$set")) source(folder)
    }
}

detekt {
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    source.from(geometrySources, placeListSources)
}

// Shared by the total report and the debug variant: variant filters replace the global ones.
val koverExcludedClasses = arrayOf("*.BuildConfig", "*.R", "*.R$*", "*.ComposableSingletons*")
val koverExcludedAnnotations =
    arrayOf(
        "androidx.compose.ui.tooling.preview.Preview",
        "io.github.buwe.trashure.ui.CoverageExcludedDispatch",
    )

kover {
    reports {
        filters {
            excludes {
                classes(*koverExcludedClasses)
                annotatedBy(*koverExcludedAnnotations)
            }
        }
        verify {
            rule {
                bound {
                    minValue.set(100)
                    coverageUnits.set(kotlinx.kover.gradle.plugin.dsl.CoverageUnit.LINE)
                }
            }
        }
        // Team decision: BRANCH 100 % applies to all code except @Composable functions,
        // whose missing branches come from the Compose compiler, not from our logic.
        variant("debug") {
            filters {
                excludes {
                    classes(*koverExcludedClasses)
                    annotatedBy(*koverExcludedAnnotations, "androidx.compose.runtime.Composable")
                }
            }
            verify {
                rule {
                    bound {
                        minValue.set(100)
                        coverageUnits.set(kotlinx.kover.gradle.plugin.dsl.CoverageUnit.BRANCH)
                    }
                }
            }
        }
    }
}

// koverVerify is the command in the chain and in CI, so it must also run the BRANCH rule.
tasks.named("koverVerify") {
    dependsOn("koverVerifyDebug")
}

// Run by hand only, never part of a build: see app/src/main/assets/places/README.md.
tasks.register<GeneratePlaceAssets>("generatePlaceAssets") {
    sources.set(rootProject.layout.projectDirectory.dir("places-src"))
    assets.set(layout.projectDirectory.dir("src/main/assets/places"))
}
