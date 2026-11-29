plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// Kotlin lint and formatting with ktlint itself, configured in .editorconfig: ./gradlew lintKotlin formatKotlin
val ktlint: Configuration = configurations.create("ktlint")

dependencies {
    ktlint(libs.ktlint.cli) {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.SHADOWED)) }
    }
}

fun ktlintTask(name: String, about: String, vararg options: String) = tasks.register<JavaExec>(name) {
    group = "verification"
    description = about
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    args(*options, "src/**/*.kt", "**/*.kts", "!**/build/**")
}

ktlintTask("lintKotlin", "Checks Kotlin style.")
ktlintTask("formatKotlin", "Fixes what ktlint can fix by itself.", "--format")
