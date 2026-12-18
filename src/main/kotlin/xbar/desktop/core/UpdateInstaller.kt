package xbar.desktop.core

/**
 * Помощник установки MSI. Живёт отдельным файлом, потому что приложение выходит
 * до установки, а PowerShell должен пережить этот выход и сообщить результат.
 */
internal data class InstallResult(val ok: Boolean, val code: Int, val version: String, val message: String = "")

/** Версия из имени установщика: X-BAR-1.0.3.msi → 1.0.3. */
internal fun installerVersion(name: String): String? =
    Regex("""(\d+\.\d+\.\d+)""").find(name)?.groupValues?.get(1)

/** Установщик не новее запущенной версии — как isStaleArchive на Android. */
internal fun isStaleInstaller(candidate: String?, current: String): Boolean =
    candidate != null && UpdateService.compareVersionNames(candidate, current) <= 0

/**
 * Портативный образ (не установленный MSI): после установки копируем файлы
 * из Program Files обратно, иначе ярлык продолжит запускать старую копию.
 */
internal fun portableTargetDir(exePath: String): String? {
    val installed = java.io.File(System.getenv("ProgramFiles") ?: "C:\\Program Files", "X-BAR").canonicalFile
    val dir = java.io.File(exePath).canonicalFile.parentFile ?: return null
    return if (dir.path.equals(installed.path, ignoreCase = true)) null else dir.path
}

/** Разбор файла результата помощника: code=0, ok=true, version=1.0.3. */
internal fun parseInstallResult(text: String): InstallResult? {
    val values = text.lineSequence()
        .mapNotNull { line ->
            val index = line.indexOf('=')
            if (index <= 0) null else line.substring(0, index).trim() to line.substring(index + 1).trim()
        }
        .toMap()
    val code = values["code"]?.toIntOrNull() ?: return null
    // ok из файла — не приговор: успех только code=0/3010 (3010 = нужна перезагрузка).
    // Коды 126/127 (pkexec/команда не найдены) и прочие ошибки установщика — провал.
    val reported = values["ok"]?.equals("true", ignoreCase = true) == true
    val ok = reported && (code == 0 || code == 3010)
    val version = values["version"].orEmpty()
    return InstallResult(ok, code, version, values["message"].orEmpty())
}

/**
 * Скрипт помощника. PowerShell 5.1 читает .ps1 без BOM как ANSI, поэтому кириллица
 * в пути пользователя ломалась — файл пишется с BOM, а аргументы msiexec передаются
 * одной строкой. UAC показывается через -Verb RunAs.
 */
internal fun buildUpdateHelperScript(
    pid: Long,
    msiPath: String,
    exePath: String,
    version: String,
    resultPath: String,
    portableTarget: String? = null,
): String {
    fun quote(value: String) = "'" + value.replace("'", "''") + "'"
    val msi = quote(msiPath)
    val exe = quote(exePath)
    val result = quote(resultPath)
    return buildString {
        appendLine("\$ErrorActionPreference = 'Stop'")
        appendLine("while (Get-Process -Id " + pid + " -ErrorAction SilentlyContinue) { Start-Sleep -Milliseconds 500 }")
        appendLine("\$result = " + result)
        appendLine("\$msi = " + msi)
        appendLine("\$version = " + quote(version))
        appendLine("\$code = -1")
        appendLine("try {")
        appendLine("    \$p = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', ('\"' + \$msi + '\"'), '/qb', '/norestart') -Verb RunAs -Wait -PassThru")
        appendLine("    \$code = \$p.ExitCode")
        appendLine("} catch { \$code = -1 }")
        appendLine("\$ok = (\$code -eq 0 -or \$code -eq 3010)")
        appendLine("\$installedDir = Join-Path \$env:ProgramFiles 'X-BAR'")
        appendLine("\$installed = Join-Path \$installedDir 'X-BAR.exe'")
        appendLine("if (\$ok) {")
        appendLine("    if (Test-Path \$installed) {")
        appendLine("        \$fileVersion = (Get-Item \$installed).VersionInfo.FileVersion")
        appendLine("        \$parsed = \$null")
        appendLine("        [void][version]::TryParse((\$fileVersion -replace '[^0-9.].*\$',''), [ref]\$parsed)")
        appendLine("        if (\$null -eq \$parsed -or \$parsed -lt [version]\$version) { \$ok = \$false }")
        appendLine("    } else { \$ok = \$false }")
        appendLine("}")
        appendLine("[System.IO.File]::WriteAllLines(\$result, @(\"code=\$code\", \"ok=\$(\$ok.ToString().ToLower())\", \"version=\$version\"), (New-Object System.Text.UTF8Encoding(\$false)))")
        appendLine("if (\$ok) {")
        appendLine("    \$started = \$false")
        if (portableTarget != null) {
            appendLine("    try {")
            appendLine("        Get-ChildItem -LiteralPath \$installedDir -Force | Copy-Item -Destination " + quote(portableTarget) + " -Recurse -Force -ErrorAction Stop")
            appendLine("        Start-Process -FilePath (Join-Path " + quote(portableTarget) + " 'X-BAR.exe')")
            appendLine("        \$started = \$true")
            appendLine("    } catch { \$started = \$false }")
        }
        appendLine("    if (-not \$started) { Start-Process -FilePath \$installed }")
        appendLine("} else { Start-Process -FilePath " + exe + " }")
    }
}
