package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/**
 * T039: правка DEBIAN/postinst в готовом deb, которую выполняет Gradle-задача
 * patchDebPostinst. Вынесено из build.gradle.kts, чтобы пересборку архива можно
 * было проверить тестом без dpkg.
 */
object LinuxDebPostinst {
    private const val MARKER = "# X-BAR: TUN capabilities"
    private val CORE_PATHS = listOf(
        "opt/x-bar/lib/app/resources/core/xray",
        "opt/x-bar/lib/app/core/xray",
    )
    private const val DEPENDS_PKEXEC = "pkexec | policykit-1"
    private const val DEPENDS_SETCAP = "libcap2-bin"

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
        // jpackage вызывает xdg-desktop-menu на шаблоне из lib; на минимальных
        // системах и на CI это падает и валит установку deb. Запись меню уже
        // лежит в /usr/share/applications, поэтому вызов не нужен.
        val cleaned = existing.replace(
            Regex("(?m)^[ \\t]*xdg-desktop-menu install[^\\r\\n]*(?:\\r?\\n)?"),
            "# X-BAR: menu entry is packaged under /usr/share/applications\n",
        )
        val snippet = buildString {
            appendLine(MARKER)
            appendLine("for core in /opt/x-bar/lib/app/resources/core/xray /opt/x-bar/lib/app/core/xray; do")
            appendLine("    if [ -f \"\$core\" ]; then")
            appendLine("        chmod 0755 \"\$core\" || true")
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
        val newlineAt = cleaned.indexOf('\n')
        val shebangLine = if (cleaned.startsWith("#!") && newlineAt >= 0) {
            cleaned.substring(0, newlineAt + 1)
        } else {
            "#!/bin/sh\n"
        }
        val rest = if (cleaned.startsWith("#!") && newlineAt >= 0) cleaned.substring(newlineAt + 1) else cleaned
        return shebangLine + snippet + rest
    }

    /**
     * На Debian 13 pkexec — отдельный пакет (policykit-1 отсутствует), setcap даёт
     * libcap2-bin. Compose DSL 1.7.3 не умеет packageDeps, поэтому дописываем Depends
     * в control при перепаковке; существующие зависимости сохраняются.
     */
    fun buildControl(existing: String): String {
        val lines = existing.split("\n").toMutableList()
        val index = lines.indexOfFirst { it.startsWith("Depends:") }
        if (index >= 0) {
            val tokens = lines[index].removePrefix("Depends:").split(',')
                .map { it.trim() }.filter { it.isNotEmpty() }
            val missing = listOf(DEPENDS_PKEXEC, DEPENDS_SETCAP).filter { needed -> !hasDependency(tokens, needed) }
            if (missing.isEmpty()) return existing
            lines[index] = "Depends: " + (tokens + missing).joinToString(", ")
        } else {
            val depends = "Depends: " + DEPENDS_PKEXEC + ", " + DEPENDS_SETCAP
            val description = lines.indexOfFirst { it.startsWith("Description:") }
            if (description >= 0) {
                lines.add(description, depends)
            } else {
                val insertAt = if (lines.lastOrNull() == "") lines.size - 1 else lines.size
                lines.add(insertAt, depends)
            }
        }
        return lines.joinToString("\n")
    }

    private fun hasDependency(tokens: List<String>, needed: String): Boolean {
        val existing = tokens.flatMap { it.split('|') }.map { it.trim() }.filter { it.isNotEmpty() }
        return needed.split('|').map { it.trim() }.any { alternative ->
            existing.any { token ->
                token == alternative || token.startsWith("\$alternative ") || token.startsWith("\$alternative(")
            }
        }
    }

    /** jpackage кладёт core/xray с правами 0644 — ядро не запускается. Выставляем 0755 до упаковки. */
    private fun ensureCoreExecutable(unpacked: Path) {
        for (relative in CORE_PATHS) {
            val core = unpacked.resolve(relative)
            if (!Files.isRegularFile(core)) continue
            try {
                Files.setPosixFilePermissions(core, PosixFilePermissions.fromString("rwxr-xr-x"))
            } catch (_: UnsupportedOperationException) {
                core.toFile().setExecutable(true, false)
            }
        }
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

        val control = unpacked.resolve("DEBIAN/control")
        if (Files.exists(control)) {
            Files.writeString(control, buildControl(Files.readString(control)))
        }
        ensureCoreExecutable(unpacked)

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
