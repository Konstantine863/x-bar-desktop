@file:OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)

plugins {
    kotlin("jvm") version "2.1.21"
    kotlin("plugin.compose") version "2.1.21"
    kotlin("plugin.serialization") version "2.1.21"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "xbar"
version = "1.2.8"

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
    implementation("com.google.zxing:core:3.4.1")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.3")
    testImplementation(compose.uiTest)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Compose UI тесты рендерят сцены без GPU: на CI Windows нет аппаратного ускорения.
    systemProperty("skiko.renderApi", "SOFTWARE")
}

// jpackage собирает только для текущей ОС; от неё зависят имена и состав пакетов.
val isWindows = System.getProperty("os.name").lowercase().contains("windows")
val isLinux = System.getProperty("os.name").lowercase().contains("linux")

// Ядро раскладывается по платформам: общие geo-ассеты, Windows- и Linux-бинарники.
// prepareAppResources из Compose копирует common/ и каталог текущей ОС, поэтому
// чужие бинарники (xray.exe на Linux, xray на Windows) в пакет не попадают.
val appResources = layout.buildDirectory.dir("appResources")
val syncAppResources by tasks.registering(Sync::class) {
    // В пакет идут только runtime-файлы: README и LICENSE платформ дублируются
    // (common + linux) и ломают prepareAppResources без стратегии дубликатов.
    from(layout.projectDirectory.dir("core/common")) {
        into("common/core")
        include("geoip.dat", "geosite.dat", "LICENSE")
    }
    from(layout.projectDirectory.dir("core/windows")) {
        into("windows/core")
        include("xray.exe", "wintun.dll", "xray_no_window.cmd", "xray_no_window.ps1", "xray_no_window.vbs", "LICENSE-Wintun")
    }
    from(layout.projectDirectory.dir("core/linux")) {
        into("linux/core")
        include("xray")
    }
    into(appResources)
}

compose.desktop {
    application {
        mainClass = "xbar.desktop.MainKt"
        // jpackage есть только в полноценном JDK: JBR из Android Studio его не содержит.
        val jdk21 = System.getenv("X_BAR_JDK") ?: System.getProperty("java.home")
        javaHome = jdk21
        nativeDistributions {
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb,
            )
            // Linux: x-bar/bin/x-bar и /opt/x-bar; Windows: X-BAR.exe и X-BAR/.
            packageName = if (isLinux) "x-bar" else "X-BAR"
            packageVersion = project.version.toString()
            appResourcesRootDir.set(appResources)
            // UUID обновления MSI: должен оставаться неизменным между версиями,
            // иначе 1.0.1 встанет рядом с 1.0.0 вместо обновления.
            windows {
                upgradeUuid = "1EE55918-2AE8-408B-8557-D8D03C37633A"
                menuGroup = "X-BAR"
                // Готовый icon.ico из прежней WPF-сборки: тот же значок в exe, ярлыках и панели задач.
                iconFile.set(project.file("src/main/resources/icon.ico"))
            }
            linux {
                packageName = "x-bar"
                debMaintainer = "Konstantine863 <Konstantine863@users.noreply.github.com>"
                appCategory = "Network"
                shortcut = true
                // icon.png 256x256 ARGB: формат, который jpackage принимает для deb.
                iconFile.set(project.file("src/main/resources/icon.png"))
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(syncAppResources) }

// Платформенные задачи jpackage отключены на чужой ОС; зависимые копирования тоже.
tasks.matching { it.name == "packageMsi" }.configureEach { onlyIf { isWindows } }
tasks.matching { it.name == "packageDeb" }.configureEach { onlyIf { isLinux } }

// Портативная сборка Windows: каталог app целиком, без установки.
val portableZip by tasks.registering(Zip::class) {
    dependsOn("createDistributable")
    onlyIf { isWindows }
    // app/<packageName> → архив с одним корнем X-BAR (без X-BAR/X-BAR).
    from(layout.buildDirectory.dir("compose/binaries/main/app/X-BAR"))
    into("X-BAR")
    archiveFileName.set("X-BAR-" + version + "-win-x64-portable.zip")
    destinationDirectory.set(layout.projectDirectory.dir("dist"))
}

// MSI кладём в dist рядом с портативной сборкой.
val collectMsi by tasks.registering(Copy::class) {
    dependsOn("packageMsi")
    onlyIf { isWindows }
    from(layout.buildDirectory.dir("compose/binaries/main/msi")) { include("*.msi") }
    into(layout.projectDirectory.dir("dist"))
}

// T039: jpackage не умеет postinst, а обновление deb заменяет core/xray и сбрасывает
// capabilities. Готовый deb распаковывается, получает DEBIAN/postinst с setcap (|| true)
// и собирается обратно с --root-owner-group: без него data.tar сохранит uid/gid сборщика,
// и установленный core/xray не будет root-owned (LinuxTunAccess вернёт Unsupported).
// Сама правка — LinuxDebPostinst в main (проверяется тестами без dpkg), здесь только запуск.
val patchDebPostinst by tasks.registering(JavaExec::class) {
    group = "build"
    description = "Добавляет в deb postinst с capabilities xray (Linux)"
    // packageDeb финализируется этой задачей; dependsOn здесь дал бы цикл.
    mustRunAfter("packageDeb")
    onlyIf { isLinux }
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("xbar.desktop.platform.linux.LinuxDebPostinstKt")
    args(layout.buildDirectory.dir("compose/binaries/main/deb").get().asFile.absolutePath)
}

tasks.matching { it.name == "packageDeb" }.configureEach { finalizedBy(patchDebPostinst) }

// deb кладём в dist; имя может получить ревизию от jpackage, публикация его нормализует.
val collectDeb by tasks.registering(Copy::class) {
    dependsOn("packageDeb", patchDebPostinst)
    onlyIf { isLinux }
    from(layout.buildDirectory.dir("compose/binaries/main/deb")) { include("*.deb") }
    into(layout.projectDirectory.dir("dist"))
}

// Портативная сборка Linux: app image x-bar заворачивается в корень X-BAR/.
val portableTar by tasks.registering(Tar::class) {
    dependsOn("createDistributable")
    onlyIf { isLinux }
    from(layout.buildDirectory.dir("compose/binaries/main/app/x-bar"))
    into("X-BAR")
    compression = org.gradle.api.tasks.bundling.Compression.GZIP
    archiveFileName.set("X-BAR-" + version + "-linux-x64-portable.tar.gz")
    destinationDirectory.set(layout.buildDirectory.dir("compose/binaries/main"))
    eachFile {
        val path = relativePath.pathString.replace('\\', '/')
        if (path == "bin/x-bar" || path.endsWith("/bin/x-bar") ||
            path.startsWith("lib/runtime/bin/") || path.contains("/lib/runtime/bin/") ||
            path == "core/xray" || path.endsWith("/core/xray")
        ) {
            permissions { unix("0755") }
        }
    }
}

// README и CI вызывают задачу linuxPortable; каноническое имя — portableTar.
tasks.register("linuxPortable") {
    group = "build"
    description = "Портативная сборка Linux (tar.gz)"
    dependsOn(portableTar)
}

tasks.register("release") {
    group = "build"
    description = "MSI, Windows zip, Linux deb и portable tar.gz в dist/"
    dependsOn(portableZip, collectMsi, collectDeb, portableTar)
}
