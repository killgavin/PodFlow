import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.podflow.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.podflow.app"
        minSdk = 26
        targetSdk = 36
        // CI passes the workflow run number so versionCode only ever increases
        // (the in-app update check compares it against the latest Release tag).
        versionCode = System.getenv("PODFLOW_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("PODFLOW_VERSION_NAME") ?: "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Fixed sideload signing, supplied only through environment variables (CI
    // secrets). Without them the release build stays unsigned, as before, so a
    // plain local build never fails for lack of a keystore.
    val keystorePath = System.getenv("PODFLOW_KEYSTORE_PATH")
    val keystorePassword = System.getenv("PODFLOW_KEYSTORE_PASSWORD")
    val keyAlias = System.getenv("PODFLOW_KEY_ALIAS")
    val keyPassword = System.getenv("PODFLOW_KEY_PASSWORD")
    signingConfigs {
        if (!keystorePath.isNullOrBlank() && !keystorePassword.isNullOrBlank() &&
            !keyAlias.isNullOrBlank() && !keyPassword.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true

            all { test ->
                test.testLogging {
                    events("passed", "skipped", "failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                }
                test.maxHeapSize = "2g"
                // Real-network tests are opt-in via -Dpodflow.networkTests=true.
                test.systemProperty(
                    "podflow.networkTests",
                    System.getProperty("podflow.networkTests", "false"),
                )
                    // Robolectric normally downloads its android-all jar at test runtime, which can
                    // stall behind proxies. Resolve it with Gradle instead and run in offline mode.
                    test.systemProperty("robolectric.offline", "true")
                    test.systemProperty(
                        "robolectric.dependency.dir",
                        layout.buildDirectory.dir("robolectric-deps").get().asFile.absolutePath,
                    )
                    test.systemProperty(
                        "robolectric.dependency.repo.url",
                        "https://repo.maven.apache.org/maven2",
                    )
                    test.systemProperty("robolectric.dependency.repo.id", "central")
                    test.dependsOn("prepareRobolectricDeps")
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

/**
 * Robolectric SDK jars are normally fetched at test runtime. Resolving the exact jar through
 * Gradle keeps the first test run fast and reproducible (and works when direct downloads stall).
 */
val robolectricSdk: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    robolectricSdk("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
}

val prepareRobolectricDeps by tasks.registering(Copy::class) {
    from(robolectricSdk)
    into(layout.buildDirectory.dir("robolectric-deps"))
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource)
    implementation(libs.androidx.media3.database)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.json)
    testImplementation(libs.kxml2)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
