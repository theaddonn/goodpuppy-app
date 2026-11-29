import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing is read from a properties file kept outside the repository.
val signing = Properties().apply {
    val file = file(
        providers.gradleProperty("goodpuppy.keystoreProperties").orNull
            ?: "${System.getProperty("user.home")}/.config/goodpuppy-android/keystore.properties",
    )
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "dev.theaddonn.goodpuppy"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.theaddonn.goodpuppy"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "2.0.0"
        buildConfigField("String", "BASE_URL", "\"https://goodpuppy.app\"")
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) {
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Point a debug build at a local server: -Pgoodpuppy.baseUrl=http://10.0.2.2:8090
            val override = providers.gradleProperty("goodpuppy.baseUrl").orNull
            if (override != null) buildConfigField("String", "BASE_URL", "\"$override\"")
            // Exercise the R8 rules against the mock: -Pgoodpuppy.minifyDebug
            if (providers.gradleProperty("goodpuppy.minifyDebug").isPresent) {
                isMinifyEnabled = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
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
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.android.activity.compose)
    implementation(libs.android.core.ktx)
    implementation(libs.android.lifecycle.process)
    implementation(libs.android.work)
    implementation(libs.coroutines.android)
}
