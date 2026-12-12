package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * T039: правка DEBIAN/postinst в готовом deb, которую выполняет Gradle-задача
 * patchDebPostinst. Вынесено из build.gradle.kts, чтобы пересборку архива можно
 * было проверить тестом без dpkg.
 */
object LinuxDebPostinst {
    private const val MARKER = "# X-BAR: TUN capabilities"

    /**
     * data.tar должен принадлежать root:root, иначе после установки core/xray
     * окажется не root-owned и LinuxTunAccess вернёт Unsupported.
     * --root-owner-group есть в dpkg 1.19+ (Ubuntu 22.04: dpkg 1.21).
     */
    fun repackCommand(unpacked: Path, output: Path): List<String> =
        listOf("dpkg-deb", "--root-owner-group", "-b", unpacked.toString(), output.toString())

    /** Возвращает postinst с выдачей capabilities, не трогая уже пропатченный файл. */
    fun buildPostinst(existing: String): String {
        if (existing.contains(MARKER)) return existing
        val snippet = buildString {
            appendLine(MARKER)
            appendLine("for core in /opt/x-bar/lib/app/resources/core/xray /opt/x-bar/lib/app/core/xray; do")
            appendLine("    if [ -f \"\$core\" ]; then")
            appendLine("        if [ -x /usr/sbin/setcap ]; then")
            appendLine("            /usr/sbin/setcap cap_net_admin,cap_net_raw+ep \"\$core\" || true")
            appendLine("        elif command -v setcap >/dev/null 2>&1; then")
            appendLine("            setcap cap_net_admin,cap_net_raw+ep \"\$core\" || true")
            appendLine("        else")
            appendLine("            echo \"X-BAR: setcap не найден, TUN-режим недоступен до установки libcap2-bin\" >&2")
            appendLine("        fi")
            appendLine("    fi")
            appendLine("done")
        }
        val newlineAt = existing.indexOf('\n')
        val shebangLine = if (existing.startsWith("#!") && newlineAt >= 0) {
            existing.substring(0, newlineAt + 1)
        } else {
            "#!/bin/sh\n"
        }
        val rest = if (existing.startsWith("#!") && newlineAt >= 0) existing.substring(newlineAt + 1) else existing
        return shebangLine + snippet + rest
    }

    private fun installDesktopEntry(unpacked: Path) {
        val desktop = unpacked.resolve("usr/share/applications/x-bar.desktop")
        Files.createDirectories(desktop.parent)
        Files.writeString(
            desktop,
            "[Desktop Entry]\n" +
                "Type=Application\n" +
                "Name=X-BAR\n" +
                "Comment=VPN client\n" +
                "Exec=/opt/x-bar/bin/x-bar\n" +
                "Icon=x-bar\n" +
                "Terminal=false\n" +
                "Categories=Network;\n",
        )
        val icon = unpacked.resolve("opt/x-bar/lib/x-bar.png")
        if (Files.isRegularFile(icon)) {
            val target = unpacked.resolve("usr/share/icons/hicolor/256x256/apps/x-bar.png")
            Files.createDirectories(target.parent)
            Files.copy(icon, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Распаковка, postinst и обратная сборка; [run] прячет ProcessBuilder и подменяется в тестах. */
    fun patchDeb(deb: Path, workRoot: Path, run: (List<String>) -> String) {
        val unpacked = workRoot.resolve(deb.fileName.toString().removeSuffix(".deb"))
        unpacked.toFile().deleteRecursively()
        run(listOf("dpkg-deb", "-R", deb.toString(), unpacked.toString()))

        val postinst = unpacked.resolve("DEBIAN/postinst")
        Files.createDirectories(postinst.parent)
        val existing = if (Files.exists(postinst)) Files.readString(postinst) else ""
        Files.writeString(postinst, buildPostinst(existing))
        postinst.toFile().setExecutable(true, false)
        postinst.toFile().setReadable(true, false)

        // jpackage 1.7.3 кладёт шаблон .desktop в lib, но не создаёт запись меню
        // в deb. Добавляем её сами: иначе после установки приложения нет в меню,
        // хотя launcher /opt/x-bar/bin/x-bar работает.
        installDesktopEntry(unpacked)

        val rebuilt = workRoot.resolve(deb.fileName.toString() + ".new")
        run(repackCommand(unpacked, rebuilt))
        Files.copy(rebuilt, deb, StandardCopyOption.REPLACE_EXISTING)
        Files.delete(rebuilt)
        unpacked.toFile().deleteRecursively()
    }
}

/** Точка входа для Gradle JavaExec: аргумент — каталог с собранными .deb. */
fun main(args: Array<String>) {
    val debDir = Path.of(args.firstOrNull() ?: error("patchDebPostinst: не передан каталог deb"))
    val debs = Files.list(debDir).use { stream ->
        stream.filter { it.fileName.toString().endsWith(".deb") }.sorted().toList()
    }
    if (debs.isEmpty()) error("patchDebPostinst: packageDeb не создал .deb в " + debDir)
    for (deb in debs) {
        LinuxDebPostinst.patchDeb(deb, debDir, ::exec)
        println("patchDebPostinst: " + deb.fileName + " обновлён")
    }
}

private fun exec(command: List<String>): String {
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    val code = process.waitFor()
    check(code == 0) { command.joinToString(" ") + " завершилась с кодом " + code + ": " + output.trim() }
    return output
}