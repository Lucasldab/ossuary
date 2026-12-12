import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.lldab.ossuary"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.lldab.ossuary"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "0.11.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("en")
        // No default address: each install enters its own hearth in Settings.
        buildConfigField("String", "DEFAULT_SERVER", "\"\"")
        buildConfigField("String", "DEFAULT_TOKEN", "\"\"")
    }

    // Room's exported schemas as debug assets: Robolectric unit tests only see the app variant's assets, and StoreMigrationTest needs them (release builds do not carry them).
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // Release signing with nocturne's key (spec D9), resolved from the environment so
    // the same build works locally and in CI. Without the password the release
    // variant stays unsigned and a fresh clone still builds.
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("OSSUARY_KEYSTORE")
                ?: "${System.getProperty("user.home")}/keystore/nocturne-release.jks"
            val ksPass = System.getenv("OSSUARY_KEYSTORE_PASSWORD")
            if (ksPass != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = System.getenv("OSSUARY_KEY_ALIAS") ?: "nocturne"
                keyPassword = System.getenv("OSSUARY_KEY_PASSWORD") ?: ksPass
            }
        }
    }

    buildTypes {
        // Side-by-side verification build: own package and a throwaway local
        // `cards serve` (adb reverse) instead of hearth. The token is not a secret:
        // it only ever opens the throwaway server.
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".verify"
            versionNameSuffix = "-verify"
            buildConfigField("String", "DEFAULT_SERVER", "\"http://127.0.0.1:18105\"")
            buildConfigField("String", "DEFAULT_TOKEN", "\"verify-token-not-a-secret-0001\"")
        }
        release {
            signingConfigs.getByName("release").storeFile?.let {
                signingConfig = signingConfigs.getByName("release")
            }
            // R8 off, as in nocturne and mrm-phone: an untested minified build would
            // reach the phone through Obtainium.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        lintConfig = file("$rootDir/lint.xml")
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }
}

base {
    archivesName.set("ossuary")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

// Spec D2: ML Kit's usage-log sender is left out of the APK. The stand-in
// CCTDestination in src/main/java takes its place; scripts/check-no-sender proves it.
configurations.all {
    exclude(group = "com.google.android.datatransport", module = "transport-backend-cct")
}

dependencies {
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)

    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.text)
    implementation(libs.zxing.core)   // QR codes, read on the phone

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
}
