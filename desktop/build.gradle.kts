import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    // How the graph is drawn, which the phone app builds too.
    sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(compose.desktop.uiTestJUnit4)
    implementation(project(":core"))
    implementation("net.sf.kxml:kxml2:2.3.0")
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "io.github.shoalapps.squill.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "CuttleNotes"
            packageVersion = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
            description = "Notes, drawings, paintings and slides, as files on your computer"
            vendor = "Cuttle Apps"
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.instrument", "jdk.unsupported")
            // These keep the ids from when it was called Squill, so installing CuttleNotes replaces it.
            linux { packageName = "squill"; iconFile.set(project.file("icon.png")); menuGroup = "Office" }
            windows { upgradeUuid = "954f988e-4be8-3077-90eb-5b9dfabb0f1d"; iconFile.set(project.file("icon.ico")); menu = true; shortcut = true }
            macOS { iconFile.set(project.file("icon.icns")) }
        }
    }
}
