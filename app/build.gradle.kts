plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rawatube.app"
    compileSdk = 37
    compileSdkMinor = 0

    defaultConfig {
        applicationId = "com.rawatube.app"
        // The build identity, so two builds can be told apart on the phone: versionCode plus
        // the short commit, both shown in Settings. Falls back cleanly with no git checkout.
        val gitSha = runCatching {
            providers.exec { commandLine("git", "rev-parse", "--short", "HEAD") }
                .standardOutput.asText.get().trim()
        }.getOrDefault("").ifBlank { "nogit" }
        minSdk = 24
        targetSdk = 36
        versionCode = 231
        versionName = "2.3.0"
        buildConfigField("String", "GIT_SHA", "\"$gitSha\"")
    }

    signingConfigs {
        // The signing key is supplied from CI secrets; CI writes app/release.keystore
        // before the build. Locally, either put the key there or point KEYSTORE_FILE at
        // it and export the passwords.
        // Note: app/release.keystore is currently still tracked in this repository, which
        // is a known issue; it is being replaced by a new key.
        create("release") {
            val keystoreFile = System.getenv("KEYSTORE_FILE")?.let { file(it) } ?: file("release.keystore")
            val storePass = System.getenv("KEYSTORE_PASSWORD")
            val alias = System.getenv("KEY_ALIAS")
            val keyPass = System.getenv("KEY_PASSWORD")
            if (keystoreFile.exists() && storePass != null && alias != null && keyPass != null) {
                storeFile = keystoreFile
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Never fall back to the debug key: an unsigned release must fail loudly
            // instead of shipping something the updater can never replace.
            signingConfig = signingConfigs.findByName("release")?.takeIf { it.storeFile != null }

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17

        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures { compose = true; buildConfig = true }






    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        jniLibs {
            // Extract native libraries on install. Uncompressed/embedded .so files
            // are the usual cause of "problem parsing the package" on older Samsung
            // Android 7/8 firmware.
            useLegacyPackaging = true
        }
        resources {
            // Licence files are NOT excluded any more: the APK is a distribution of
            // GPL-3.0 and Apache-2.0 code, and stripping META-INF/AL2.0,
            // META-INF/LGPL2.1, DEPENDENCIES and the bundled LICENSE files removed the
            // notices those licences require the build to carry.
            excludes += listOf(
                "META-INF/*.kotlin_module",

                "META-INF/com/android/build/**",
                "META-INF/version-control-info.textproto",
                "META-INF/*.version",


                "google/**",
                "kotlin/**",

                "okhttp3/internal/publicsuffix/publicsuffixes.gz",

                "org/mozilla/javascript/resources/Messages_*.properties",

                "DebugProbesKt.bin",
            )
        }
    }
}

// Compose compiler reports make recomposition cost visible instead of guessed at; the
// files land in app/build/compose_compiler/ and are read by hand.
composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    val media3 = "1.10.1"

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    // Background downloads: a dataSync worker that survives a process kill, a reboot and a swipe
    // from recents, instead of a START_NOT_STICKY service that did not.
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")


    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("io.github.kyant0:shapes:1.2.1")

    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-muxer:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui-compose:$media3")

    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.5")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.guava:guava:33.3.1-android")


    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// A release build with no keystore used to succeed and quietly emit an unsigned APK, which
// then refuses to install over the signed build users already have. Fail the build instead,
// and only when a release build actually runs so debug builds stay keystore-free.
// CI builds an unsigned release on purpose to exercise R8, and says so with
// -PallowUnsignedRelease=true; without that flag a missing keystore is an error.
val allowUnsignedRelease = providers.gradleProperty("allowUnsignedRelease").orNull == "true"
val releaseSigningConfig = android.signingConfigs.getByName("release")
tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    doFirst {
        if (!allowUnsignedRelease && releaseSigningConfig.storeFile == null) {
            throw GradleException(
                "No release keystore: set KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS and " +
                    "KEY_PASSWORD (or put the key at app/release.keystore). Refusing to build " +
                    "an unsigned release APK that cannot install over the signed build.",
            )
        }
    }
}
