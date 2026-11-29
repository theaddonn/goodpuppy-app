import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "dev.theaddonn.goodpuppy.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
        androidResources { enable = true }
        // OkHttp asks Android a few questions that plain JVM tests can answer with defaults.
        withHostTest { isReturnDefaultValues = true }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    // Integration tests run against tools/mock-server when GP_MOCK_URL is set.
    // The simulator only sees variables that carry this prefix.
    tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
        providers.environmentVariable("GP_MOCK_URL").orNull?.let { environment("SIMCTL_CHILD_GP_MOCK_URL", it, false) }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            implementation(libs.navigationevent.compose)
            api(libs.lifecycle.viewmodel.compose)
            api(libs.lifecycle.viewmodel.savedstate)
            api(libs.lifecycle.runtime.compose)
            api(libs.coroutines.core)
            api(libs.serialization.json)
            implementation(libs.datetime)
            implementation(libs.atomicfu)
            api(libs.ktor.core)
            implementation(libs.qrcode)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            // Reads back the QR codes the app draws.
            implementation(libs.zxing.core)
        }
        androidMain.dependencies {
            implementation(libs.ktor.okhttp)
            implementation(libs.android.activity.compose)
            implementation(libs.android.core.ktx)
            implementation(libs.coroutines.android)
        }
        jvmMain {
            // The same font file the Android app uses.
            resources.srcDir("src/androidMain/res/font")
            dependencies {
                implementation(libs.ktor.okhttp)
            }
        }
        iosMain.dependencies {
            implementation(libs.ktor.darwin)
        }
    }
}
