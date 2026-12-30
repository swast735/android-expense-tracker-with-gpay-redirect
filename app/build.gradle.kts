import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.spendguard"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.spendguard"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "2.6"
    }
    // Your own signing key, kept out of git: see "Signing" in the README. Without it, builds use the
    // debug key, and those won't install over an app signed with another key.
    val own = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
        val p = Properties().apply { f.inputStream().use { load(it) } }
        signingConfigs.create("personal") {
            storeFile = rootProject.file(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
            enableV3Signing = true
        }
    } ?: signingConfigs.getByName("debug")
    // Both editions are the same app to Android, so either installs over the other and keeps its data.
    flavorDimensions += "edition"
    productFlavors {
        create("standard") { isDefault = true }
        create("full")
    }
    buildTypes {
        debug { signingConfig = own }
        release { signingConfig = own }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxParallelForks = 2; it.maxHeapSize = "2g" }
    }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    testImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.espresso:espresso-core:3.5.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
