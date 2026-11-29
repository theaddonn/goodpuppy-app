import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

// The installers carry the version the app itself reports.
val appVersion: String = providers
    .fileContents(
        layout.projectDirectory.file("../shared/src/commonMain/kotlin/dev/theaddonn/goodpuppy/Graph.kt"),
    )
    .asText.get()
    .let { checkNotNull(Regex("""APP_VERSION = "([^"]+)"""").find(it)) { "No APP_VERSION in Graph.kt" } }
    .groupValues[1]

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
    // Notifications with buttons, and the tray icon, on Linux.
    implementation(libs.dbus.core)
    implementation(libs.dbus.unixsocket)
    // dbus-java logs through SLF4J, which complains without somewhere to log to.
    runtimeOnly(libs.slf4j.nop)
    testImplementation(kotlin("test"))
    testImplementation(libs.coroutines.test)
}

compose.desktop {
    application {
        mainClass = "dev.theaddonn.goodpuppy.desktop.MainKt"
        // To give windows the name of the launcher entry (see nameWindows); the package is Linux's only.
        if (System.getProperty("os.name") == "Linux") jvmArgs += "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED"

        // Installed copies are upgraded by matching the package name, upgradeUuid and bundleID, and
        // Windows can't move from a per-user to a per-machine install: never change any of these.
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "GoodPuppy"
            packageVersion = appVersion
            description = "Unofficial client for goodpuppy.app"
            vendor = "theaddonn"
            // The MIT license is only for the code: see the README.
            copyright = "Unofficial client. GoodPuppy's name and design belong to the site's author."
            // The runtime holds only these and Compose's defaults, and a missing one shows up only in an
            // installed app. After adding a library, run jdeps over every jar: `suggestRuntimeModules`
            // misses some, such as what dbus-java needs to log in to the session bus.
            modules(
                "java.instrument", // coroutines
                "java.management", // Ktor
                "jdk.accessibility", // screen readers on Windows
                "jdk.net", // dbus-java
                "jdk.security.auth", // dbus-java
                "jdk.unsupported", // coroutines, Okio
            )

            linux {
                packageName = "goodpuppy"
                iconFile.set(layout.projectDirectory.file("icons/icon.png"))
                debMaintainer = "theaddonn@users.noreply.github.com"
                appCategory = "net"
                menuGroup = "Network;"
                shortcut = true
            }
            windows {
                upgradeUuid = "f44dd5dd-6efc-4bcc-b0d2-c1b713a2d4cc"
                iconFile.set(layout.projectDirectory.file("icons/icon.ico"))
                // No administrator needed.
                perUserInstall = true
                menu = true
                menuGroup = "GoodPuppy"
                shortcut = true
            }
            macOS {
                bundleID = "dev.theaddonn.goodpuppy"
                iconFile.set(layout.projectDirectory.file("icons/icon.icns"))
            }
        }
    }
}

// The app image as an archive, for Linux systems that don't take a .deb.
tasks.register<Tar>("packagePortable") {
    dependsOn("createDistributable")
    from(layout.buildDirectory.dir("compose/binaries/main/app"))
    compression = Compression.GZIP
    archiveFileName = "GoodPuppy-$appVersion-linux-x64.tar.gz"
    destinationDirectory = layout.buildDirectory.dir("compose/binaries/main/portable")
    // The launcher has to stay executable.
    useFileSystemPermissions()
}

// Only a run from Gradle may be pointed at another server (GP_BASE_URL); an installed app can't be.
tasks.withType<JavaExec>().configureEach {
    systemProperty("goodpuppy.dev", "true")
}
