package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

/**
 * T029 (портативная часть) / SC-009: tar.gz Linux упаковывает app image x-bar в X-BAR/
 * и сохраняет исполняемый бит лаунчера, рантайма и ядра. На Windows-хосте сам архив
 * не собирается, поэтому проверяются правила упаковки в build.gradle.kts.
 */
class PortableArchiveTest {

    private val root: Path = generateSequence(Path.of("").toAbsolutePath().normalize()) { it.parent }
        .firstOrNull { Files.isDirectory(it.resolve("core/linux")) }
        ?: error("корень проекта с core/linux не найден")

    private val build: String = Files.readString(root.resolve("build.gradle.kts"))

    @Test
    fun archiveWrapsLinuxAppImageIntoXBarDirectory() {
        assertContains(build, "from(layout.buildDirectory.dir(\"compose/binaries/main/app/x-bar\"))")
        assertContains(build, "into(\"X-BAR\")")
        assertContains(build, "X-BAR-\" + version + \"-linux-x64-portable.tar.gz\"")
        assertContains(build, "Compression.GZIP")
    }

    @Test
    fun executablePermissionsAreSetForLauncherRuntimeAndCore() {
        assertContains(build, "permissions { unix(\"0755\") }")
        assertContains(build, "path == \"bin/x-bar\"")
        assertContains(build, "lib/runtime/bin/")
        assertContains(build, "path == \"core/xray\"")
    }

    @Test
    fun portableTaskIsTheCanonicalEntryPoint() {
        assertContains(build, "tasks.register(\"linuxPortable\")")
        assertContains(build, "dependsOn(portableTar)")
        assertTrue(
            build.contains("packageName = if (isLinux) \"x-bar\" else \"X-BAR\""),
            "Linux app image должен называться x-bar (путь bin/x-bar)",
        )
    }
}
