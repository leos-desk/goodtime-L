import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.shared)
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
    implementation(libs.jna.platform)
    testImplementation(kotlin("test"))
    testImplementation(libs.androidx.sqlite.bundled)
}

val windowsMsiVersion = libs.versions.app.version.name.get()
val windowsUpgradeUuid = "11f4b844-ca62-538c-ac9e-1143151e3621"
val distributionResources = layout.buildDirectory.dir("distribution-resources")
val stageDesktopLicense = tasks.register<Copy>("stageDesktopLicense") {
    from(rootProject.layout.projectDirectory.file("COPYING.md"))
    into(distributionResources.map { it.dir("common") })
}

compose.desktop {
    application {
        mainClass = "com.apps.adrcotfas.goodtime.desktop.MainKt"
        jvmArgs += "-Dgoodtime.version=$windowsMsiVersion"
        providers.gradleProperty("goodtime.desktop.dataDir").orNull?.let { dataDir ->
            val directory = rootProject.file(dataDir)
            jvmArgs += "-Dgoodtime.desktop.dataDir=${directory.absoluteFile.invariantSeparatorsPath}"
            jvmArgs += "-Dskiko.data.path=${directory.resolve("skiko").absoluteFile.invariantSeparatorsPath}"
        }
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Goodtime-L"
            packageVersion = windowsMsiVersion
            appResourcesRootDir.set(distributionResources)
            modules("java.management", "java.naming", "java.sql", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                iconFile.set(layout.projectDirectory.file("installer/windows/Goodtime-L.ico"))
                perUserInstall = true
                dirChooser = true
                msiPackageVersion = windowsMsiVersion
                upgradeUuid = windowsUpgradeUuid
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(stageDesktopLicense)
}

if (System.getProperty("os.name").startsWith("Windows")) {
    val projectInstaller = layout.projectDirectory.dir("installer/windows")
    val composeBinaries = layout.buildDirectory.dir("compose/binaries/main")
    val image = composeBinaries.map { it.dir("app/Goodtime-L") }
    val output = composeBinaries.map { it.dir("msi") }
    val wix = rootProject.layout.buildDirectory.dir("wix311")
    val jdk = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }
    val localizedMsi = tasks.register<Exec>("packageWindowsInstaller") {
        group = "distribution"
        description = "Packages the multilingual Goodtime-L Windows MSI."
        dependsOn("createDistributable", ":unzipWix")
        inputs.dir(projectInstaller)
        inputs.dir(image)
        inputs.property("installerVersion", windowsMsiVersion)
        inputs.property("upgradeUuid", windowsUpgradeUuid)
        outputs.file(output.map { it.file("Goodtime-L-$windowsMsiVersion.msi") })
        doFirst {
            commandLine(
                "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File",
                projectInstaller.file("package.ps1").asFile.absolutePath,
                "-JdkPath", jdk.get().metadata.installationPath.asFile.absolutePath,
                "-WixPath", wix.get().asFile.absolutePath,
                "-AppImage", image.get().asFile.absolutePath,
                "-OutputDirectory", output.get().asFile.absolutePath,
                "-Version", windowsMsiVersion,
                "-UpgradeUuid", windowsUpgradeUuid,
            )
        }
    }
    // Keep the Compose entry point and output path while producing a single localized MSI.
    tasks.matching { it.name == "packageMsi" }.configureEach {
        dependsOn(localizedMsi)
        onlyIf("The multilingual Windows installer has already been packaged") { false }
    }
}
