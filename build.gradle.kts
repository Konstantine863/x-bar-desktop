plugins {
    kotlin("jvm") version "2.1.21"
    kotlin("plugin.compose") version "2.1.21"
    kotlin("plugin.serialization") version "2.1.21"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "xbar"
version = "1.0.2"

repositories {
    mavenCentral()
    google()
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.0")
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// Ядро (xray.exe, wintun.dll, geo-ассеты) кладётся рядом с exe каталогом core.
val appResources = layout.buildDirectory.dir("appResources")
val syncAppResources by tasks.registering(Sync::class) {
    from(layout.projectDirectory.dir("core")) { into("common/core") }
    into(appResources)
}

compose.desktop {
    application {
        mainClass = "xbar.desktop.MainKt"
        // jpackage есть только в полноценном JDK: JBR из Android Studio его не содержит.
        val jdk21 = System.getenv("X_BAR_JDK") ?: (System.getProperty("user.home") + "\\jdk21\\jdk-21.0.13.1+2")
        javaHome = jdk21
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "X-BAR"
            packageVersion = "1.0.2"
            appResourcesRootDir.set(appResources)
            // UUID обновления MSI: должен оставаться неизменным между версиями,
            // иначе 1.0.1 встанет рядом с 1.0.0 вместо обновления.
            windows {
                upgradeUuid = "1EE55918-2AE8-408B-8557-D8D03C37633A"
                menuGroup = "X-BAR"
                // Готовый icon.ico из прежней WPF-сборки: тот же значок в exe, ярлыках и панели задач.
                iconFile.set(project.file("src/main/resources/icon.ico"))
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(syncAppResources) }

// Портативная сборка: каталог app целиком, без установки.
val portableZip by tasks.registering(Zip::class) {
    dependsOn("createDistributable")
    // app/<packageName> → архив с одним корнем X-BAR (без X-BAR/X-BAR).
    from(layout.buildDirectory.dir("compose/binaries/main/app/X-BAR"))
    into("X-BAR")
    archiveFileName.set("X-BAR-" + version + "-win-x64-portable.zip")
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
}

// MSI кладём в dist рядом с портативной сборкой.
val collectMsi by tasks.registering(Copy::class) {
    dependsOn("packageMsi")
    from(layout.buildDirectory.dir("compose/binaries/main/msi")) { include("*.msi") }
    into(layout.projectDirectory.dir("dist"))
}

tasks.register("release") {
    group = "build"
    description = "MSI и портативная сборка в dist/"
    dependsOn(collectMsi, portableZip)
}