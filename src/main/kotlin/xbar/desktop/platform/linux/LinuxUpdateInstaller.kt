package xbar.desktop.platform.linux

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import xbar.desktop.data.AppLog
import xbar.desktop.platform.AssetKind
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.ProcessCommandRunner
import xbar.desktop.platform.UpdateLaunchResult

/**
 * Установка обновлений Linux: install-update.sh + pkexec dpkg или распаковка tar.gz.
 * Helper живёт отдельным процессом, ждёт выхода GUI, пишет общий
 * updates/update-result.txt и перезапускает приложение (contracts/update-helper.md).
 */
class LinuxUpdateInstaller(
    private val paths: LinuxPaths,
    @Suppress("unused") private val runner: CommandRunner = ProcessCommandRunner,
    private val pkexecMissing: () -> Boolean = { false },
) {
    fun install(file: Path, version: String, exePath: Path?): UpdateLaunchResult {
        val name = file.fileName?.toString().orEmpty()
        val kind = when {
            name.endsWith(".deb", ignoreCase = true) -> AssetKind.LINUX_DEB
            name.endsWith(".tar.gz", ignoreCase = true) -> AssetKind.LINUX_TAR_GZ
            else -> return UpdateLaunchResult(false, "Неизвестный тип пакета: " + name)
        }
        if (!Files.isRegularFile(file)) {
            return UpdateLaunchResult(false, "Пакет обновления не найден: " + name)
        }
        if (!version.matches(VERSION_PATTERN)) {
            return UpdateLaunchResult(false, "Некорректная версия обновления: " + version)
        }
        // pkexec нужен только для pkexec dpkg -i; tar.gz распаковывается без него.
        if (kind == AssetKind.LINUX_DEB && pkexecMissing()) {
            val message = "pkexec не найден: автообновление deb невозможно. Установите " +
                LinuxPrivilegeTools.INSTALL_HINT + " (на старых системах — policykit-1)"
            AppLog.e(TAG, message)
            return UpdateLaunchResult(false, message)
        }
        val updates = paths.dataDir.resolve("updates")
        val helperPath = updates.resolve("install-update.sh")
        val result = updates.resolve("update-result.txt")
        val log = updates.resolve("install-update.log")
        return try {
            Files.createDirectories(updates)
            setMode(updates, "rwx------")
            Files.deleteIfExists(result)
            val packagePath = file.toAbsolutePath()
            val pid = ProcessHandle.current().pid()
            val script: String
            val command: List<String>
            when (kind) {
                AssetKind.LINUX_DEB -> {
                    script = buildLinuxDebUpdateScript()
                    command = linuxDebUpdateCommand(helperPath, pid, packagePath, version, result, log)
                }
                else -> {
                    val appRoot = paths.appRoot.toAbsolutePath()
                    // После замены каталога путь тот же: сборка перезапускает свой bin/x-bar.
                    val launch = exePath?.takeIf { it.isAbsolute }?.let { Path.of(it.toString()) }
                        ?: appRoot.resolve("bin").resolve("x-bar")
                    script = buildLinuxTarUpdateScript()
                    command = linuxTarUpdateCommand(
                        helperPath, pid, packagePath, version, appRoot, launch, result, log,
                    )
                }
            }
            // UTF-8 без BOM: sh читает байты, BOM попал бы в первую команду.
            Files.writeString(helperPath, script, StandardCharsets.UTF_8)
            setMode(helperPath, "rwx------")
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()))
                .start()
            AppLog.i(TAG, "Помощник установки запущен: " + name)
            UpdateLaunchResult(true)
        } catch (t: Throwable) {
            AppLog.e(TAG, "Помощник установки не запущен", t)
            UpdateLaunchResult(false, t.message ?: "Не удалось запустить установку")
        }
    }

    private fun setMode(path: Path, mode: String) {
        runCatching { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(mode)) }
            .onFailure {
                if (it !is UnsupportedOperationException) {
                    AppLog.w(TAG, "Права " + mode + " не выставлены для " + path.fileName + ": " + it.message)
                }
            }
    }

    private companion object {
        const val TAG = "UpdateLinux"

        /** Версия попадает в staging-каталог: не пускаем слэши и пробелы. */
        val VERSION_PATTERN = Regex("""[0-9A-Za-z][0-9A-Za-z._-]*""")
    }
}

/**
 * Helper для deb. Аргументы: PID, DEB, VERSION, RESULT, LOG — каждым отдельным
 * элементом ProcessBuilder, без склейки в sh -c.
 */
internal fun linuxDebUpdateCommand(
    helper: Path,
    pid: Long,
    deb: Path,
    version: String,
    result: Path,
    log: Path,
): List<String> = listOf(
    "/bin/sh", helper.toString(), pid.toString(), deb.toString(), version,
    result.toString(), log.toString(),
)

/**
 * Helper для tar.gz. Аргументы: PID, ARCHIVE, VERSION, APP_ROOT, LAUNCH, RESULT, LOG.
 * Пути с пробелами/кириллицей остаются отдельными аргументами.
 */
internal fun linuxTarUpdateCommand(
    helper: Path,
    pid: Long,
    archive: Path,
    version: String,
    appRoot: Path,
    launch: Path,
    result: Path,
    log: Path,
): List<String> = listOf(
    "/bin/sh", helper.toString(), pid.toString(), archive.toString(), version,
    appRoot.toString(), launch.toString(), result.toString(), log.toString(),
)

/**
 * Скрипт deb: ждёт PID, ставит пакет через pkexec dpkg -i, пишет
 * updates/update-result.txt (code/ok/version) и перезапускает x-bar.
 */
internal fun buildLinuxDebUpdateScript(): String = buildString {
    appendLine("#!/bin/sh")
    appendLine("set -eu")
    appendLine("pid=\"\$1\"; deb=\"\$2\"; version=\"\$3\"; result=\"\$4\"; log=\"\$5\"")
    appendLine("log_line() { printf '%s %s\\n' \"\$(date -u +%FT%TZ)\" \"\$*\" >>\"\$log\"; }")
    appendLine("write_result() {")
    appendLine("  code=\"\$1\"; ok=\"\$2\"")
    appendLine("  tmp=\"\$result.tmp.\$\$\"")
    appendLine("  printf 'code=%s\\nok=%s\\nversion=%s\\n' \"\$code\" \"\$ok\" \"\$version\" >\"\$tmp\"")
    appendLine("  mv \"\$tmp\" \"\$result\"")
    appendLine("}")
    appendLine("fail() { log_line \"FAIL: \$*\"; write_result \"\${1:-1}\" false; exit 1; }")
    appendLine("trap 'fail 1' HUP INT TERM")
    // pkexec нужен для pkexec dpkg -i: если его нет, пишем результат и выходим (ТЗ п.4).
    appendLine("if ! command -v pkexec >/dev/null 2>&1; then")
    appendLine("  log_line \"FAIL: pkexec не найден: установите pkexec libcap2-bin\"")
    appendLine("  write_result 127 false")
    appendLine("  printf 'message=%s\\n' \"pkexec не найден: установите pkexec libcap2-bin\" >>\"\$result\"")
    appendLine("  exit 1")
    appendLine("fi")
    appendLine("i=0")
    appendLine("while kill -0 \"\$pid\" 2>/dev/null; do")
    appendLine("  i=\$((i + 1))")
    appendLine("  if [ \"\$i\" -gt 120 ]; then fail 2; fi")
    appendLine("  sleep 0.5")
    appendLine("done")
    appendLine("log_line \"pkexec dpkg -i \$deb\"")
    appendLine("if pkexec dpkg -i \"\$deb\" >>\"\$log\" 2>&1; then")
    appendLine("  :")
    appendLine("else")
    appendLine("  code=\$?")
    appendLine("  fail \"\$code\"")
    appendLine("fi")
    appendLine("write_result 0 true")
    appendLine("launch=/opt/x-bar/bin/x-bar")
    appendLine("if [ ! -x \"\$launch\" ]; then")
    appendLine("  launch=\"\$(command -v x-bar || true)\"")
    appendLine("fi")
    appendLine("if [ -n \"\$launch\" ] && [ -x \"\$launch\" ]; then")
    appendLine("  log_line \"restart \$launch\"")
    appendLine("  nohup \"\$launch\" >/dev/null 2>&1 &")
    appendLine("else")
    appendLine("  log_line \"WARN: x-bar not found; launch manually\"")
    appendLine("fi")
}

/**
 * Скрипт tar.gz: распаковка в staging рядом с архивом, проверка bin/x-bar,
 * замена app_root с rollback, chmod 0755, перезапуск и общий результат.
 */
internal fun buildLinuxTarUpdateScript(): String = buildString {
    appendLine("#!/bin/sh")
    appendLine("set -eu")
    appendLine("pid=\"\$1\"; archive=\"\$2\"; version=\"\$3\"; app_root=\"\$4\"; launch=\"\$5\"; result=\"\$6\"; log=\"\$7\"")
    appendLine("log_line() { printf '%s %s\\n' \"\$(date -u +%FT%TZ)\" \"\$*\" >>\"\$log\"; }")
    appendLine("write_result() {")
    appendLine("  code=\"\$1\"; ok=\"\$2\"")
    appendLine("  tmp=\"\$result.tmp.\$\$\"")
    appendLine("  printf 'code=%s\\nok=%s\\nversion=%s\\n' \"\$code\" \"\$ok\" \"\$version\" >\"\$tmp\"")
    appendLine("  mv \"\$tmp\" \"\$result\"")
    appendLine("}")
    appendLine("fail() { log_line \"FAIL: \$*\"; write_result \"\${1:-1}\" false; exit 1; }")
    appendLine("trap 'fail 1' HUP INT TERM")
    appendLine("i=0")
    appendLine("while kill -0 \"\$pid\" 2>/dev/null; do")
    appendLine("  i=\$((i + 1))")
    appendLine("  if [ \"\$i\" -gt 120 ]; then fail 2; fi")
    appendLine("  sleep 0.5")
    appendLine("done")
    // T076: не распаковываем архив, если в нём абсолютные пути или '..'.
    appendLine("stage_list=\"\$(dirname \"\$archive\")/staging-list-\$\$.txt\"")
    appendLine("if ! tar -tzf \"\$archive\" >\"\$stage_list\" 2>>\"\$log\"; then")
    appendLine("  rm -f \"\$stage_list\"; fail 3")
    appendLine("fi")
    appendLine("if grep -Eq '(^/|(^|/)\\.\\.(/|\$))' \"\$stage_list\"; then")
    appendLine("  log_line \"UNSAFE archive path\"; rm -f \"\$stage_list\"; fail 3")
    appendLine("fi")
    appendLine("rm -f \"\$stage_list\"")
    appendLine("stage=\"\$(dirname \"\$archive\")/staging-\$version-\$\$\"")
    appendLine("rm -rf \"\$stage\"")
    appendLine("mkdir -p \"\$stage\"")
    appendLine("if tar -xzf \"\$archive\" -C \"\$stage\" >>\"\$log\" 2>&1; then")
    appendLine("  :")
    appendLine("else")
    appendLine("  code=\$?")
    appendLine("  rm -rf \"\$stage\"")
    appendLine("  fail \"\$code\"")
    appendLine("fi")
    appendLine("if [ -f \"\$stage/X-BAR/bin/x-bar\" ]; then")
    appendLine("  chmod 0755 \"\$stage/X-BAR/bin/x-bar\"")
    appendLine("fi")
    appendLine("for core in \"\$stage/X-BAR/lib/app/resources/core/xray\" \"\$stage/X-BAR/resources/core/xray\"; do")
    appendLine("  if [ -f \"\$core\" ]; then chmod 0755 \"\$core\"; fi")
    appendLine("done")
    appendLine("if [ ! -x \"\$stage/X-BAR/bin/x-bar\" ]; then")
    appendLine("  rm -rf \"\$stage\"")
    appendLine("  fail 4")
    appendLine("fi")
    appendLine("old=\"\$app_root.old.\$\$\"")
    appendLine("if ! mv \"\$app_root\" \"\$old\"; then")
    appendLine("  rm -rf \"\$stage\"")
    appendLine("  fail 5")
    appendLine("fi")
    appendLine("if mv \"\$stage/X-BAR\" \"\$app_root\"; then")
    appendLine("  rm -rf \"\$old\"")
    appendLine("else")
    appendLine("  if mv \"\$old\" \"\$app_root\"; then")
    appendLine("    log_line \"rollback ok\"")
    appendLine("  else")
    appendLine("    log_line \"CRITICAL: rollback failed\"")
    appendLine("  fi")
    appendLine("  rm -rf \"\$stage\"")
    appendLine("  fail 6")
    appendLine("fi")
    appendLine("rm -rf \"\$stage\"")
    appendLine("write_result 0 true")
    appendLine("if [ -x \"\$launch\" ]; then")
    appendLine("  log_line \"restart \$launch\"")
    appendLine("  nohup \"\$launch\" >/dev/null 2>&1 &")
    appendLine("else")
    appendLine("  log_line \"WARN: \$launch not executable\"")
    appendLine("fi")
}
