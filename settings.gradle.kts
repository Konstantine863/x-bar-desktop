plugins {
    // Позволяет Gradle скачать JDK 21 под jvmToolchain(21), когда в системе
    // установлен только один JDK (сейчас — JBR 25 из Android Studio).
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "X-BAR-desktop"
