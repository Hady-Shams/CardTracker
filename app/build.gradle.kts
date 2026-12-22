plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.example.cardtracker"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.cardtracker"
        minSdk = 26
        targetSdk = 34
        versionCode = 1105
        versionName = "10.7.35"
    }

    signingConfigs {
        // Release signing comes from environment variables (GitHub Secrets in CI, see SIGNING.md).
        // When they are not set a release build fails loudly (checkReleaseSigning at the end of this
        // file) instead of silently signing with the debug key.
        create("release") {
            val ksFile = System.getenv("KEYSTORE_FILE")
            if (ksFile != null) {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("KEY_ALIAS") ?: ""
                keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
        }
        release {
            isMinifyEnabled = false
            // No fallback to the debug key: an APK signed with a different key cannot install over
            // the previous one. checkReleaseSigning (end of this file) fails the build instead.
            signingConfig = if (System.getenv("KEYSTORE_FILE") != null) signingConfigs.getByName("release")
                else null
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")
    implementation("com.google.mlkit:text-recognition:16.0.0")
    testImplementation("junit:junit:4.13.2")
}

// A release APK must be signed with the same key as the version already on the phone, otherwise
// Android refuses to install it as an update ("App not installed"). A CI runner generates a fresh
// debug key on every job, so falling back to the debug key silently produces an APK that needs an
// uninstall first. Fail loudly instead. Debug builds never depend on this task, so they are unaffected.
val checkReleaseSigning by tasks.registering {
    group = "verification"
    description = "Fails a release build when the release signing values are missing."
    doLast {
        val required = listOf("KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
        val missing = required.filter { System.getenv(it).isNullOrBlank() }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release signing is not configured: missing " + missing.joinToString(", ") + ". " +
                    "A release APK must be signed with the same key as the version already installed, " +
                    "otherwise the phone refuses to install it as an update. Set the four signing values " +
                    "(see SIGNING.md), or build the debug variant."
            )
        }
        val ks = file(System.getenv("KEYSTORE_FILE")!!)
        if (!ks.exists()) {
            throw GradleException(
                "Release signing is not configured: KEYSTORE_FILE points to " + ks.absolutePath +
                    ", which does not exist. See SIGNING.md."
            )
        }
    }
}

tasks.matching {
    it.name.startsWith("assembleRelease") || it.name.startsWith("bundleRelease") || it.name == "packageRelease"
}.configureEach {
    dependsOn(checkReleaseSigning)
}
