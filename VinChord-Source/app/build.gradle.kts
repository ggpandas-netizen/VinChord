plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.vinchord.player"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.vinchord.player"
        minSdk = 29
        targetSdk = 37
        versionCode = 348
        versionName = "1.0.0-beta.36"
        // Direct GitHub Releases OTA install flag (set false + drop REQUEST_INSTALL_PACKAGES for Play Store builds)
        buildConfigField("Boolean", "ALLOW_IN_APP_OTA_INSTALL", "true")
        // Open-source-only Apple public artist page portrait lookup (set false + delete OpenSourceAppleArtistPortraitProvider.kt for Play Store builds)
        buildConfigField("Boolean", "ENABLE_OPEN_SOURCE_ARTIST_SCRAPE", "true")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        // Dual-ABI APKs (arm64-v8a + armeabi-v7a) are produced via splits.abi below
        // with identical applicationId, versionCode, and versionName.
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared", "-DCMAKE_SUPPRESS_REGENERATION=ON", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON")
            }
        }
    }

    signingConfigs {
        create("releaseKeystore") {
            val ksPath = System.getenv("VINCHORD_KEYSTORE_PATH") ?: "release.keystore"
            val ksFile = file(ksPath)
            if (ksFile.exists() && !System.getenv("VINCHORD_KEYSTORE_PASSWORD").isNullOrBlank()) {
                storeFile = ksFile
                storePassword = System.getenv("VINCHORD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VINCHORD_KEY_ALIAS") ?: "vinchord"
                keyPassword = System.getenv("VINCHORD_KEY_PASSWORD") ?: System.getenv("VINCHORD_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val hasPersistentKeystore = file(System.getenv("VINCHORD_KEYSTORE_PATH") ?: "release.keystore").exists() &&
                !System.getenv("VINCHORD_KEYSTORE_PASSWORD").isNullOrBlank()
            val unsignedRelease = project.findProperty("vinchord.unsignedRelease") == "true" ||
                System.getenv("VINCHORD_UNSIGNED_RELEASE") == "true"
            val requireReleaseSigning = project.findProperty("vinchord.requireReleaseSigning") == "true" ||
                System.getenv("VINCHORD_REQUIRE_RELEASE_SIGNING") == "true" ||
                gradle.startParameter.taskNames.any {
                    it.contains("bundleRelease", ignoreCase = true) ||
                        it.contains("publishRelease", ignoreCase = true)
                }
            signingConfig = when {
                unsignedRelease -> null
                hasPersistentKeystore -> signingConfigs.getByName("releaseKeystore")
                requireReleaseSigning -> throw org.gradle.api.GradleException(
                    "Release signing keystore is required for release artifacts. " +
                        "Set VINCHORD_KEYSTORE_PATH and VINCHORD_KEYSTORE_PASSWORD."
                )
                else -> {
                    logger.warn("VinChord: VINCHORD_KEYSTORE_PATH/PASSWORD not set; signing alpha APK with debug keystore.")
                    signingConfigs.getByName("debug")
                }
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        prefab = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/DEPENDENCIES",
                "/META-INF/*.version",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose_stability.conf"))
    if (project.findProperty("composeCompilerReports") == "true") {
        val reportsDir = layout.buildDirectory.dir("compose_compiler")
        reportsDestination.set(reportsDir)
        metricsDestination.set(reportsDir)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.window:window:1.5.1")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("dev.chrisbanes.haze:haze:2.2.0")
    implementation("dev.chrisbanes.haze:haze-blur:2.2.0")
    implementation("dev.chrisbanes.haze:haze-glass:2.2.0")

    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-common:1.11.1")
    implementation("com.google.android.gms:play-services-cast-framework:23.0.0")
    implementation("androidx.mediarouter:mediarouter:1.9.1")
    implementation("com.google.oboe:oboe:1.11.2")
    // MIT-licensed BeatWeave neural beat/downbeat & bar planning (NO GPL rubberband module)
    implementation("io.github.adrielggmotion.beatweave:analysis:0.10.0")
    implementation("io.github.adrielggmotion.beatweave:learned-beats:0.10.0")

    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("androidx.room:room-paging:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.paging:paging-runtime:3.5.3")
    implementation("androidx.paging:paging-compose:3.5.3")

    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.palette:palette-ktx:1.0.0")

    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.guava:guava:33.0.0-android")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
