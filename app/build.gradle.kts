import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.glowlauncher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.glowlauncher"
        minSdk = 34
        targetSdk = 36
        versionCode = 78
        versionName = "1.11.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("signing/glow-debug.keystore")
            storePassword = "glowlauncher"
            keyAlias = "glowdebug"
            keyPassword = "glowlauncher"
        }
    }

    // The Play Store build's key. It never goes in this repository: signing/play.properties and the
    // keystore it names are ignored by git. Without them, that build comes out unsigned.
    val playKey = rootProject.file("signing/play.properties").takeIf { it.exists() }?.let { file ->
        Properties().apply { file.inputStream().use(::load) }
    }
    if (playKey != null) signingConfigs.create("play") {
        storeFile = rootProject.file("signing/" + playKey.getProperty("storeFile"))
        storePassword = playKey.getProperty("storePassword")
        keyAlias = playKey.getProperty("keyAlias")
        keyPassword = playKey.getProperty("keyPassword")
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Sign release (isDebuggable = false, full ART AOT Compose speed!) with the exact same
            // keystore so updates install cleanly in-place over v0.1.2/v0.1.3 with zero uninstall.
            signingConfig = signingConfigs.getByName("debug")
            // R8 strips unused library code: about 21 MB down to a few MB, so updates download fast.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // ./gradlew bundlePlay makes the file to upload to the Play Store.
        create("play") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.findByName("play")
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
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)

    implementation(libs.androidx.palette.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
