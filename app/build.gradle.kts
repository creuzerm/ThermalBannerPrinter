import java.io.File
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.creuzerm.thermalbanner"
    compileSdk = 34
    buildToolsVersion = "34.0.0"

    val propVersionCode = (project.findProperty("versionCode")?.toString()?.toIntOrNull())
        ?: System.getenv("VERSION_CODE")?.toIntOrNull()
        ?: 20000
    val propVersionName = (project.findProperty("versionName")?.toString()?.takeIf { it.isNotBlank() })
        ?: System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: "2.0.0"

    val releaseStorePath = (project.findProperty("RELEASE_STORE_FILE")?.toString())
        ?: System.getenv("RELEASE_STORE_FILE")
    val releaseStorePassword = (project.findProperty("RELEASE_STORE_PASSWORD")?.toString())
        ?: System.getenv("RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = (project.findProperty("RELEASE_KEY_ALIAS")?.toString())
        ?: System.getenv("RELEASE_KEY_ALIAS")
    val releaseKeyPassword = (project.findProperty("RELEASE_KEY_PASSWORD")?.toString())
        ?: System.getenv("RELEASE_KEY_PASSWORD")

    val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank() &&
        File(releaseStorePath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.creuzerm.thermalbanner"
        minSdk = 26
        targetSdk = 34
        versionCode = propVersionCode
        versionName = propVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testCoverage {
        jacocoVersion = "0.8.12"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric tests need the merged manifest and resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            test.maxHeapSize = "2g"
            test.extensions.findByType(JacocoTaskExtension::class.java)?.apply {
                // Robolectric loads classes without a code source; count them, but not JDK internals.
                isIncludeNoLocationClasses = true
                excludes = listOf("jdk.internal.*")
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.caverock:androidsvg-aar:1.4")

    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit-ktx:1.2.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.09.03"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
